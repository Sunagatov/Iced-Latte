package com.zufar.icedlatte.payment.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.stripe.model.checkout.Session;
import com.zufar.icedlatte.cart.api.CartCheckoutApi;
import com.zufar.icedlatte.order.api.OrderPaymentApi;
import com.zufar.icedlatte.payment.entity.Payment;
import com.zufar.icedlatte.payment.entity.PaymentStatus;
import com.zufar.icedlatte.payment.repository.PaymentRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings("unused") // Spring injects this service into payment flows.
public class PaymentConfirmationService {

    private final OrderPaymentApi orderPaymentApi;
    private final PaymentRepository paymentRepository;
    private final CartCheckoutApi cartCheckoutApi;

    @Transactional
    public void confirmPaid(UUID orderId, Session stripeSession, PaymentConfirmationSource source) {
        String eventType = source.eventType();
        Payment payment = paymentRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (payment == null || payment.getStatus().isTerminal()) {
            String logMessage = "payment.paid.skipped: orderId={}, status={}, source={}";
            String paymentStatus = payment != null ? payment.getStatus().name() : "missing";
            log.info(logMessage, orderId, paymentStatus, eventType);
            return;
        }

        Long stripeAmount = stripeSession.getAmountTotal();
        String stripeCurrency = stripeSession.getCurrency();
        String paymentIntent = stripeSession.getPaymentIntent();
        if (stripeAmount == null
                || stripeCurrency == null
                || paymentIntent == null
                || !matchesExpectedAmount(payment.getAmountMinor(), stripeAmount, stripeSession)
                || !stripeCurrency.equalsIgnoreCase(payment.getCurrency())) {
            String logMessage =
                    "payment.reconciliation_failed: orderId={}, expected={}_{}, stripe={}_{}, paymentIntentPresent={}, source={}";
            boolean paymentIntentPresent = paymentIntent != null;
            log.error(
                    logMessage,
                    orderId,
                    payment.getAmountMinor(),
                    payment.getCurrency(),
                    stripeAmount,
                    stripeCurrency,
                    paymentIntentPresent,
                    eventType);
            markReconciliationFailed(payment, source, eventType);
            return;
        }

        payment.setProviderPaymentIntentId(paymentIntent);
        payment.setRawEventId(source.eventId());
        payment.setLatestEventType(eventType);

        if (!orderPaymentApi.confirmPayment(orderId, source.confirmationReason())) {
            payment.setStatus(PaymentStatus.RECONCILIATION_FAILED);
            paymentRepository.save(payment);
            log.warn("payment.order_transition_failed: orderId={}, source={}", orderId, eventType);
            return;
        }

        payment.setStatus(PaymentStatus.PAID);
        paymentRepository.save(payment);
        orderPaymentApi.assignPaymentIntent(orderId, paymentIntent);
        cartCheckoutApi.deleteCartForUser(payment.getUserId());
        String logMessage = "payment.confirmed: orderId={}, paymentIntentId={}, source={}";
        log.info(logMessage, orderId, paymentIntent, eventType);
    }

    private static boolean matchesExpectedAmount(long expectedSubtotal, long total, Session session) {
        var details = session.getTotalDetails();
        Long reportedShipping = details == null ? null : details.getAmountShipping();
        long shipping = reportedShipping == null ? 0L : reportedShipping;
        Long subtotal = session.getAmountSubtotal();
        // Checkout chooses the shipping rate. Verify the trusted breakdown against the order's item subtotal.
        return shipping >= 0
                && shipping <= total
                && total - shipping == expectedSubtotal
                && (subtotal == null ? shipping == 0 : subtotal == expectedSubtotal);
    }

    private void markReconciliationFailed(Payment payment, PaymentConfirmationSource source, String eventType) {
        payment.setStatus(PaymentStatus.RECONCILIATION_FAILED);
        payment.setRawEventId(source.eventId());
        payment.setLatestEventType(eventType);
        paymentRepository.save(payment);
    }
}
