package com.zufar.icedlatte.payment.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class StripePropertiesTest {
    @Test
    void disabledStripeAllowsUnconfiguredCredentials() {
        assertThatCode(() -> new StripeProperties(false, "", "", "usd", List.of()))
                .doesNotThrowAnyException();
    }

    @Test
    void enabledStripeAcceptsOnlyTestModeCredentials() {
        for (String key : List.of("sk_test_synthetic", "rk_test_synthetic")) {
            assertThatCode(() -> new StripeProperties(true, key, "whsec_synthetic", "usd", List.of()))
                    .doesNotThrowAnyException();
        }
        for (String key : List.of("sk_live_synthetic", "rk_live_synthetic", "placeholder", " sk_test_synthetic", "")) {
            assertThatThrownBy(() -> new StripeProperties(true, key, "whsec_synthetic", "usd", List.of()))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void enabledStripeRequiresWebhookConfiguration() {
        assertThatThrownBy(() -> new StripeProperties(true, "sk_test_synthetic", "", "usd", List.of()))
                .isInstanceOf(IllegalStateException.class);
    }
}
