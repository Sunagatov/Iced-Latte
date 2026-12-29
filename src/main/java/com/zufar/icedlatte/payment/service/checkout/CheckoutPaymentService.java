package com.zufar.icedlatte.payment.service.checkout;

import java.net.URI;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.zufar.icedlatte.common.exception.BadRequestException;
import com.zufar.icedlatte.common.monitoring.AbuseSignalRecorder;
import com.zufar.icedlatte.common.turnstile.TurnstileProperties;
import com.zufar.icedlatte.common.turnstile.TurnstileVerificationRequest;
import com.zufar.icedlatte.common.turnstile.TurnstileVerifier;
import com.zufar.icedlatte.openapi.dto.CheckoutResponseDto;
import com.zufar.icedlatte.openapi.dto.CreateCheckoutRequestDto;
import com.zufar.icedlatte.payment.dto.CheckoutPreparation;
import com.zufar.icedlatte.payment.dto.StripeSessionResult;
import com.zufar.icedlatte.payment.exception.StripeSessionException;
import com.zufar.icedlatte.security.api.CurrentUserProvider;
import com.zufar.icedlatte.security.api.dto.CurrentUserSnapshot;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Non-transactional coordinator for the checkout flow. TX A (prepareCheckout) → Stripe API call → TX B
 * (saveStripeDetails).
 *
 * <p>Iced Latte uses Stripe test mode only — no real money is charged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "stripe.enabled", havingValue = "true")
@SuppressWarnings("unused") // Spring injects this service and calls it from web entry points.
public class CheckoutPaymentService {

    private final CurrentUserProvider currentUserProvider;
    private final CheckoutPaymentTransactionService txService;
    private final StripeCheckoutSessionCreator stripeSessionCreator;
    private final StripeSessionGateway stripeSessionGateway;
    private final TurnstileVerifier turnstileVerifier;
    private final TurnstileProperties turnstileProperties;
    private final AbuseSignalRecorder abuseSignalRecorder;

    public CheckoutResponseDto checkout(CreateCheckoutRequestDto request, String idempotencyKey) {
        return checkout(request, idempotencyKey, null);
    }

    public CheckoutResponseDto checkout(CreateCheckoutRequestDto request, String idempotencyKey, String remoteIp) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required and must not be blank.");
        }
        if (idempotencyKey.length() > 100) {
            throw new BadRequestException("Idempotency-Key must be at most 100 characters.");
        }
        if (turnstileProperties.checkoutEnabled()) {
            turnstileVerifier.verify(
                    TurnstileVerificationRequest.forAction(request.getTurnstileToken(), remoteIp, "checkout"));
        }

        CurrentUserSnapshot user = currentUserProvider.get();
        UUID userId = user.id();
        String customerEmail = user.email();

        // Stage 1: DB transaction — validate, create order + payment, commit
        CheckoutPreparation prepared = prepareCheckout(userId, request, idempotencyKey);

        UUID orderId = prepared.order().id();
        if (prepared.providerSessionId() != null) {
            return retrieveCheckout(orderId, prepared.providerSessionId());
        }

        StripeSessionResult stripeResult = stripeSessionCreator.create(prepared, customerEmail);
        txService.saveStripeDetails(orderId, stripeResult);
        log.info("checkout.created: orderId={}", orderId);
        return response(orderId, stripeResult);
    }

    private CheckoutPreparation prepareCheckout(UUID userId, CreateCheckoutRequestDto request, String idempotencyKey) {
        try {
            return txService.prepareCheckout(userId, request, idempotencyKey);
        } catch (DataIntegrityViolationException e) {
            abuseSignalRecorder.record("checkout", "idempotency_collision");
            log.info("checkout.idempotency_collision");
            return txService.findExistingCheckout(userId, idempotencyKey).orElseThrow(() -> e);
        }
    }

    /**
     * Handles idempotent retry. Session.retrieve() is a remote Stripe API call and MUST remain outside
     * any @Transactional method.
     */
    private CheckoutResponseDto retrieveCheckout(UUID orderId, String sessionId) {
        try {
            Session session = stripeSessionGateway.retrieve(sessionId);
            if ("expired".equals(session.getStatus())) {
                throw new BadRequestException(
                        "Previous checkout session expired. Please retry with a new Idempotency-Key.");
            }
            if ("complete".equals(session.getStatus())) {
                // Session completion does not prove that payment has settled.
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Checkout has already completed. Check the order status.");
            }
            if (!"open".equals(session.getStatus())) {
                throw new StripeSessionException("Unexpected checkout session status", null);
            }
            return response(orderId, new StripeSessionResult(sessionId, session.getUrl()));
        } catch (StripeException e) {
            throw new StripeSessionException("Failed to retrieve existing session", e);
        }
    }

    private static CheckoutResponseDto response(UUID orderId, StripeSessionResult stripeResult) {
        return new CheckoutResponseDto()
                .orderId(orderId)
                .stripeSessionId(stripeResult.sessionId())
                .checkoutUrl(URI.create(stripeResult.checkoutUrl()));
    }
}
