package com.zufar.icedlatte.payment.service.checkout;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.zufar.icedlatte.cart.api.CartCheckoutApi;
import com.zufar.icedlatte.cart.api.dto.CartSnapshot;
import com.zufar.icedlatte.common.exception.BadRequestException;
import com.zufar.icedlatte.openapi.dto.AddressDto;
import com.zufar.icedlatte.openapi.dto.CreateCheckoutRequestDto;
import com.zufar.icedlatte.order.api.OrderCheckoutApi;
import com.zufar.icedlatte.order.api.OrderPaymentApi;
import com.zufar.icedlatte.order.api.OrderSnapshot;
import com.zufar.icedlatte.order.api.OrderStatusSnapshot;
import com.zufar.icedlatte.order.api.dto.CheckoutOrderRequest;
import com.zufar.icedlatte.order.api.dto.OrderAddressRequest;
import com.zufar.icedlatte.payment.config.StripeProperties;
import com.zufar.icedlatte.payment.dto.CheckoutPreparation;
import com.zufar.icedlatte.payment.dto.StripeSessionResult;
import com.zufar.icedlatte.payment.entity.Payment;
import com.zufar.icedlatte.payment.entity.PaymentProvider;
import com.zufar.icedlatte.payment.entity.PaymentStatus;
import com.zufar.icedlatte.payment.repository.PaymentRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Transactional methods for the checkout flow, extracted into a separate bean to avoid Spring self-invocation
 * on @Transactional (proxy-based AOP).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings("unused") // Spring injects this bean; transactional entry points are framework-managed.
public class CheckoutPaymentTransactionService {

    // Stripe Checkout in payment mode accepts one line per cart row, regardless of quantity.
    private static final int MAX_STRIPE_LINE_ITEMS = 100;

    private final PaymentRepository paymentRepository;
    private final OrderPaymentApi orderPaymentApi;
    private final OrderCheckoutApi orderCheckoutApi;
    private final CartCheckoutApi cartCheckoutApi;
    private final StripeProperties stripeProperties;

    @Transactional
    public CheckoutPreparation prepareCheckout(UUID userId, CreateCheckoutRequestDto request, String idempotencyKey) {
        // Application-level idempotency: same user + same key → return existing
        Optional<CheckoutPreparation> existing = findExistingCheckout(userId, idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        CartSnapshot cart = cartCheckoutApi.getByUserIdOrThrow(userId);
        if (cart.items().isEmpty()) {
            throw new BadRequestException("Cannot checkout: shopping cart is empty");
        }
        if (cart.items().size() > MAX_STRIPE_LINE_ITEMS) {
            throw new BadRequestException("Checkout supports at most " + MAX_STRIPE_LINE_ITEMS + " line items");
        }

        CheckoutOrderRequest checkoutOrderRequest = toCheckoutOrderRequest(request);
        OrderSnapshot order = orderCheckoutApi.createPendingPaymentOrderSnapshot(userId, checkoutOrderRequest, cart);

        Payment payment = Payment.builder()
                .orderId(order.id())
                .userId(userId)
                .provider(PaymentProvider.STRIPE)
                .status(PaymentStatus.CREATED)
                .amountMinor(toMinorUnits(order.itemsTotalPrice()))
                .currency(stripeProperties.currency())
                .checkoutIdempotencyKey(idempotencyKey)
                .build();
        payment = paymentRepository.saveAndFlush(payment);

        return new CheckoutPreparation(order, null, payment.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public Optional<CheckoutPreparation> findExistingCheckout(UUID userId, String idempotencyKey) {
        return paymentRepository
                .findByCheckoutIdempotencyKeyAndUserId(idempotencyKey, userId)
                .map(existing -> {
                    requireOpenPayment(existing);
                    // Use fetch join when Stripe session wasn't created yet — retry path needs Order.items.
                    OrderSnapshot order = (existing.getProviderSessionId() == null
                            ? orderPaymentApi.getSnapshotWithItems(existing.getOrderId())
                            : orderPaymentApi.getSnapshot(existing.getOrderId()));
                    log.info("checkout.idempotent_hit: orderId={}", order.id());
                    if (!userId.equals(order.userId()) || order.status() != OrderStatusSnapshot.PENDING_PAYMENT) {
                        throw checkoutConflict();
                    }
                    return new CheckoutPreparation(order, existing.getProviderSessionId(), existing.getCreatedAt());
                });
    }

    @Transactional
    public void saveStripeDetails(UUID orderId, StripeSessionResult stripeResult) {
        // Use the same row lock as webhooks, only after the remote call has returned.
        Payment payment = paymentRepository.findByOrderIdForUpdate(orderId).orElseThrow();
        requireOpenPayment(payment);
        if (!orderPaymentApi.isPendingPayment(orderId, payment.getUserId())) {
            throw checkoutConflict();
        }
        if (payment.getProviderSessionId() != null) {
            if (!payment.getProviderSessionId().equals(stripeResult.sessionId())) {
                throw checkoutConflict();
            }
            return;
        }
        payment.setProviderSessionId(stripeResult.sessionId());
        payment.setStatus(PaymentStatus.STRIPE_SESSION_CREATED);
    }

    private static void requireOpenPayment(Payment payment) {
        if (payment.getStatus() == PaymentStatus.EXPIRED) {
            throw new BadRequestException(
                    "Previous checkout session expired. Please retry with a new Idempotency-Key.");
        }
        PaymentStatus expected =
                payment.getProviderSessionId() == null ? PaymentStatus.CREATED : PaymentStatus.STRIPE_SESSION_CREATED;
        if (payment.getStatus() != expected) {
            throw checkoutConflict();
        }
    }

    private static ResponseStatusException checkoutConflict() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT, "Checkout has already progressed. Check the order status.");
    }

    private long toMinorUnits(BigDecimal amount) {
        return amount.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    private static CheckoutOrderRequest toCheckoutOrderRequest(CreateCheckoutRequestDto request) {
        AddressDto address = request.getAddress();
        return new CheckoutOrderRequest(
                request.getRecipientName(),
                request.getRecipientSurname(),
                request.getRecipientPhone(),
                request.getDeliveryAddressId(),
                address == null ? null : toAddressRequest(address));
    }

    private static OrderAddressRequest toAddressRequest(AddressDto address) {
        return new OrderAddressRequest(
                requireAddressPart(address.getCountry(), "country"),
                requireAddressPart(address.getCity(), "city"),
                requireAddressPart(address.getLine(), "line"),
                requireAddressPart(address.getPostcode(), "postcode"));
    }

    private static String requireAddressPart(String value, String fieldName) {
        if (value == null) {
            throw new BadRequestException("Address field '" + fieldName + "' must be provided.");
        }
        return value;
    }
}
