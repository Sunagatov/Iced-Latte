package com.zufar.icedlatte.payment.endpoint;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.zufar.icedlatte.common.util.ClientIpExtractor;
import com.zufar.icedlatte.payment.service.PaymentStatusService;
import com.zufar.icedlatte.payment.service.checkout.CheckoutPaymentService;
import com.zufar.icedlatte.payment.service.webhook.StripeWebhookService;

class StripeWebhookRawBodyTest {
    @Test
    void jsonObjectsReachSignatureVerificationWithoutReserialization() throws Exception {
        var service = mock(StripeWebhookService.class);
        var endpoint = new PaymentEndpoint(
                mock(CheckoutPaymentService.class),
                mock(PaymentStatusService.class),
                service,
                mock(HttpServletRequest.class),
                mock(ClientIpExtractor.class));
        var mvc = MockMvcBuilders.standaloneSetup(endpoint).build();
        String payload = "{\n  \"id\": \"evt_synthetic\", \"data\": { \"object\": {\"description\":\"café\"} }\n}";
        mvc.perform(post("/api/v1/payment/stripe/webhook")
                        .header("Stripe-Signature", "synthetic-signature")
                        .contentType(MediaType.APPLICATION_JSON)
                        .characterEncoding("UTF-8")
                        .content(payload))
                .andExpect(status().isOk());
        verify(service).processWebhook(payload, "synthetic-signature");
    }
}
