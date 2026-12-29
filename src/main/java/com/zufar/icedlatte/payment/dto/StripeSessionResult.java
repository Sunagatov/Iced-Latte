package com.zufar.icedlatte.payment.dto;

import com.zufar.icedlatte.payment.exception.StripeSessionException;

public record StripeSessionResult(String sessionId, String checkoutUrl) {
    public StripeSessionResult {
        if (sessionId == null || sessionId.isBlank() || checkoutUrl == null || checkoutUrl.isBlank()) {
            throw new StripeSessionException("Missing hosted checkout session ID or URL", null);
        }
    }
}
