package com.zufar.icedlatte.payment.endpoint;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.stripe.Stripe;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import com.zufar.icedlatte.cart.endpoint.CartEndpoint;
import com.zufar.icedlatte.payment.entity.Payment;
import com.zufar.icedlatte.payment.entity.PaymentStatus;
import com.zufar.icedlatte.payment.repository.PaymentRepository;
import com.zufar.icedlatte.payment.service.checkout.StripeSessionGateway;
import com.zufar.icedlatte.test.config.AuthenticatedUserIntegrationSupport;
import com.zufar.icedlatte.user.api.UserLookupApi;

@DisplayName("Payment checkout integration tests")
class PaymentCheckoutIntegrationTest extends AuthenticatedUserIntegrationSupport {

    private static final String SIGNING_KEY = UUID.randomUUID().toString();
    private static final String PRODUCT_ID = "418499f3-d951-40bf-9414-5cb90ab21ecb";
    private final String sessionId = "cs_test_checkout_" + UUID.randomUUID();
    private final String checkoutUrl = "https://checkout.stripe.test/session/" + sessionId;
    private static final String RETRY_SESSION_ID = "cs_test_checkout_retry_456";
    private static final String RETRY_CHECKOUT_URL = "https://checkout.stripe.test/session/cs_test_checkout_retry_456";

    @MockitoBean
    private StripeSessionGateway stripeSessionGateway;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private UserLookupApi userLookupApi;

    @DynamicPropertySource
    static void stripeProperties(DynamicPropertyRegistry registry) {
        registry.add("stripe.enabled", () -> "true");
        registry.add("stripe.webhook-secret", () -> SIGNING_KEY);
    }

    @BeforeEach
    void setUpStripeGateway() throws StripeException {
        Session createdSession = new Session();
        createdSession.setId(sessionId);
        createdSession.setUrl(checkoutUrl);

        Session retrievedSession = new Session();
        retrievedSession.setId(sessionId);
        retrievedSession.setUrl(checkoutUrl);
        retrievedSession.setStatus("open");

        when(stripeSessionGateway.create(any(SessionCreateParams.class), anyString()))
                .thenReturn(createdSession);
        when(stripeSessionGateway.retrieve(sessionId)).thenReturn(retrievedSession);
    }

    @Test
    void delayedPaymentNeedsSignedSuccessBeforeCheckoutShowsPaid() throws Exception {
        AuthenticatedUser user = registerAndAuthenticateUser();
        addCartItem(user, PRODUCT_ID, 1);
        UUID orderId = UUID.fromString(given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(200)
                .extract()
                .path("orderId"));
        Payment payment = paymentRepository.findByOrderId(orderId).orElseThrow();
        deliverSession(payment, "checkout.session.completed", "unpaid", "evt_" + UUID.randomUUID());
        assertThat(paymentRepository.findByOrderId(orderId).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.AWAITING_ASYNC_CONFIRMATION);

        String successId = "evt_" + UUID.randomUUID();
        deliverSession(payment, "checkout.session.async_payment_succeeded", "paid", successId);
        deliverSession(payment, "checkout.session.async_payment_succeeded", "paid", successId);

        Payment confirmed = paymentRepository.findByOrderId(orderId).orElseThrow();
        assertThat(confirmed.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(confirmed.getRawEventId()).isEqualTo(successId);
        assertThat(confirmed.getProviderPaymentIntentId()).isEqualTo("pi_" + orderId);
        var status = given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .get("/checkout/{orderId}/status", orderId)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        assertThat(status.getString("paymentStatus")).isEqualTo("PAID");
        assertThat(status.getString("orderStatus")).isEqualTo("PAID");
    }

    private void deliverSession(Payment payment, String type, String status, String eventId) throws Exception {
        String payload = """
                {"id":"%s","object":"event","api_version":"%s","type":"%s","livemode":false,
                 "data":{"object":{"object":"checkout.session","id":"%s","client_reference_id":"%s",
                 "payment_status":"%s","payment_intent":"pi_%s","currency":"usd","amount_total":%d}}}
                """.formatted(
                        eventId,
                        Stripe.API_VERSION,
                        type,
                        sessionId,
                        payment.getOrderId(),
                        status,
                        payment.getOrderId(),
                        payment.getAmountMinor());
        long timestamp = Instant.now().getEpochSecond();
        String signature = Webhook.Util.computeHmacSha256(SIGNING_KEY, timestamp + "." + payload);
        given(jsonSpec("/api/v1/payment"))
                .header("Stripe-Signature", "t=" + timestamp + ",v1=" + signature)
                .body(payload)
                .post("/stripe/webhook")
                .then()
                .statusCode(200);
    }

    @Test
    void cancellationDuringSessionCreationPreventsTheRedirect() throws StripeException {
        AuthenticatedUser user = registerAndAuthenticateUser();
        addCartItem(user, PRODUCT_ID, 1);
        when(stripeSessionGateway.create(any(SessionCreateParams.class), anyString()))
                .thenAnswer(invocation -> {
                    SessionCreateParams params = invocation.getArgument(0);
                    given(authenticatedJsonSpec("/api/v1/orders", user.accessToken()))
                            .post("/" + params.getClientReferenceId() + "/cancel")
                            .then()
                            .statusCode(HttpStatus.OK.value());
                    Session session = new Session();
                    session.setId(sessionId);
                    session.setUrl(checkoutUrl);
                    return session;
                });

        given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(HttpStatus.CONFLICT.value());
    }

    @ParameterizedTest
    @CsvSource({"complete,409", "expired,400", "open,502"})
    void checkoutRetryWithoutARedirectCannotStartAnotherPayment(String status, int expectedStatus)
            throws StripeException {
        AuthenticatedUser user = registerAndAuthenticateUser();
        addCartItem(user, PRODUCT_ID, 1);
        String key = UUID.randomUUID().toString();
        UUID orderId = UUID.fromString(given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", key)
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(200)
                .extract()
                .path("orderId"));

        Session session = new Session();
        session.setId(sessionId);
        session.setStatus(status);
        when(stripeSessionGateway.retrieve(sessionId)).thenReturn(session);

        given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", key)
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(expectedStatus);

        verify(stripeSessionGateway, times(1)).create(any(SessionCreateParams.class), anyString());
        verify(stripeSessionGateway).retrieve(sessionId);
        assertThat(paymentRepository.findByOrderId(orderId).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.STRIPE_SESSION_CREATED);
    }

    @Test
    @DisplayName("reuses persisted checkout for the same idempotency key")
    void reusesPersistedCheckoutForSameIdempotencyKey() throws StripeException {
        AuthenticatedUser user = registerAndAuthenticateUser();
        UUID userId = userLookupApi.getUserByEmail(user.email()).id();
        addCartItem(user, PRODUCT_ID, 2);

        var firstResponse = given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", "checkout-key-123")
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .jsonPath();

        var secondResponse = given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", "checkout-key-123")
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .jsonPath();

        UUID orderId = UUID.fromString(firstResponse.getString("orderId"));
        assertThat(secondResponse.getString("orderId")).isEqualTo(orderId.toString());
        assertThat(firstResponse.getString("stripeSessionId")).isEqualTo(sessionId);
        assertThat(secondResponse.getString("stripeSessionId")).isEqualTo(sessionId);
        assertThat(firstResponse.getString("checkoutUrl")).isEqualTo(checkoutUrl);
        assertThat(secondResponse.getString("checkoutUrl")).isEqualTo(checkoutUrl);

        Payment payment = paymentRepository
                .findByCheckoutIdempotencyKeyAndUserId("checkout-key-123", userId)
                .orElseThrow();
        assertThat(payment.getOrderId()).isEqualTo(orderId);
        assertThat(payment.getProviderSessionId()).isEqualTo(sessionId);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.STRIPE_SESSION_CREATED);
        assertThat(payment.getCurrency()).isEqualTo("usd");
        assertThat(payment.getAmountMinor())
                .isEqualTo(BigDecimal.valueOf(15.98).movePointRight(2).longValueExact());

        assertThat(paymentRepository.findAll().stream()
                        .filter(saved -> userId.equals(saved.getUserId()))
                        .count())
                .isEqualTo(1);

        verify(stripeSessionGateway, times(1)).create(any(SessionCreateParams.class), anyString());
        verify(stripeSessionGateway, times(1)).retrieve(sessionId);
    }

    @Test
    @DisplayName("retries a failed Stripe session with the same idempotency key without duplicating payment state")
    void retriesFailedStripeSessionWithoutDuplicatingPaymentState() throws StripeException {
        reset(stripeSessionGateway);

        Session createdSession = new Session();
        createdSession.setId(RETRY_SESSION_ID);
        createdSession.setUrl(RETRY_CHECKOUT_URL);

        when(stripeSessionGateway.create(any(SessionCreateParams.class), anyString()))
                .thenThrow(new AuthenticationException("boom", null, null, HttpStatus.UNAUTHORIZED.value()))
                .thenReturn(createdSession);

        AuthenticatedUser user = registerAndAuthenticateUser();
        UUID userId = userLookupApi.getUserByEmail(user.email()).id();
        addCartItem(user, PRODUCT_ID, 2);

        given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", "checkout-retry-key-123")
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(HttpStatus.BAD_GATEWAY.value());

        Payment failedPayment = paymentRepository
                .findByCheckoutIdempotencyKeyAndUserId("checkout-retry-key-123", userId)
                .orElseThrow();
        UUID persistedOrderId = failedPayment.getOrderId();
        // A second HTTP request after a lost response must replay identical provider parameters.
        // Cross the original second even on a fast local database.
        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(4))
                .until(() -> java.time.Instant.now().getEpochSecond()
                        > failedPayment.getCreatedAt().toEpochSecond() + 1);
        addCartItem(user, PRODUCT_ID, 1);
        assertThat(failedPayment.getProviderSessionId()).isNull();
        assertThat(failedPayment.getStatus()).isEqualTo(PaymentStatus.CREATED);

        var retryResponse = given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                .header("Idempotency-Key", "checkout-retry-key-123")
                .body(checkoutRequestJson())
                .post("/checkout")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .jsonPath();

        assertThat(retryResponse.getString("orderId")).isEqualTo(persistedOrderId.toString());
        assertThat(retryResponse.getString("stripeSessionId")).isEqualTo(RETRY_SESSION_ID);
        assertThat(retryResponse.getString("checkoutUrl")).isEqualTo(RETRY_CHECKOUT_URL);

        Payment recoveredPayment = paymentRepository
                .findByCheckoutIdempotencyKeyAndUserId("checkout-retry-key-123", userId)
                .orElseThrow();
        assertThat(recoveredPayment.getId()).isEqualTo(failedPayment.getId());
        assertThat(recoveredPayment.getOrderId()).isEqualTo(persistedOrderId);
        assertThat(recoveredPayment.getProviderSessionId()).isEqualTo(RETRY_SESSION_ID);
        assertThat(recoveredPayment.getStatus()).isEqualTo(PaymentStatus.STRIPE_SESSION_CREATED);
        assertThat(paymentRepository.findAll().stream()
                        .filter(saved -> userId.equals(saved.getUserId()))
                        .count())
                .isEqualTo(1);

        ArgumentCaptor<SessionCreateParams> requests = ArgumentCaptor.forClass(SessionCreateParams.class);
        verify(stripeSessionGateway, times(2))
                .create(requests.capture(), org.mockito.ArgumentMatchers.eq("checkout-session:" + persistedOrderId));
        assertThat(requests.getAllValues().getLast().toMap())
                .isEqualTo(requests.getAllValues().getFirst().toMap());
        assertThat(requests.getValue().getExpiresAt())
                .isEqualTo(failedPayment.getCreatedAt().plusMinutes(31).toEpochSecond());
        verify(stripeSessionGateway, times(0)).retrieve(anyString());
    }

    @ParameterizedTest
    @EnumSource(
            value = PaymentStatus.class,
            names = {"PAID", "AWAITING_ASYNC_CONFIRMATION", "REFUNDED"})
    void aLateSessionResponseCannotUndoAWebhook(PaymentStatus webhookStatus) throws StripeException {
        AuthenticatedUser user = registerAndAuthenticateUser();
        UUID userId = userLookupApi.getUserByEmail(user.email()).id();
        addCartItem(user, PRODUCT_ID, 1);
        String key = UUID.randomUUID().toString();
        when(stripeSessionGateway.create(any(SessionCreateParams.class), anyString()))
                .thenAnswer(call -> {
                    // Another transaction committed while the checkout request was waiting on Stripe.
                    Payment payment = paymentRepository
                            .findByCheckoutIdempotencyKeyAndUserId(key, userId)
                            .orElseThrow();
                    payment.setStatus(webhookStatus);
                    paymentRepository.saveAndFlush(payment);
                    Session session = new Session();
                    session.setId(sessionId);
                    session.setUrl(checkoutUrl);
                    return session;
                });

        for (int attempt = 0; attempt < 2; attempt++) {
            var response = given(authenticatedJsonSpec("/api/v1/payment", user.accessToken()))
                    .header("Idempotency-Key", key)
                    .body(checkoutRequestJson())
                    .post("/checkout");
            Payment payment = paymentRepository
                    .findByCheckoutIdempotencyKeyAndUserId(key, userId)
                    .orElseThrow();
            assertThat(payment.getStatus()).isEqualTo(webhookStatus);
            assertThat(response.statusCode()).isEqualTo(409);
        }
        verify(stripeSessionGateway).create(any(SessionCreateParams.class), anyString());
    }

    private void addCartItem(AuthenticatedUser user, String productId, int quantity) {
        given(authenticatedJsonSpec(CartEndpoint.CART_URL, user.accessToken()))
                .body("""
                        {
                          "items": [
                            {
                              "productId": "%s",
                              "productQuantity": %d
                            }
                          ]
                        }
                        """.formatted(productId, quantity))
                .post("/items")
                .then()
                .statusCode(HttpStatus.OK.value());
    }

    private static String checkoutRequestJson() {
        return """
                {
                  "recipientName": "John",
                  "recipientSurname": "Doe",
                  "recipientPhone": "+44123456789",
                  "address": {
                    "country": "UK",
                    "city": "London",
                    "line": "221B Baker Street",
                    "postcode": "NW1 6XE"
                  }
                }
                """;
    }
}
