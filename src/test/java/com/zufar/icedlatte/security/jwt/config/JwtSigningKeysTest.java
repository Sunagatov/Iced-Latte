package com.zufar.icedlatte.security.jwt.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("JwtSigningKeys unit tests")
class JwtSigningKeysTest {

    @ParameterizedTest
    @CsvSource({"32,HS256", "48,HS384", "64,HS512"})
    @DisplayName("builds separate signing keys from the configured access and refresh secrets")
    void buildsSeparateSigningKeysFromConfiguredSecrets(int length, String algorithm) {
        String secret = Base64.getEncoder().encodeToString(new byte[length]);
        byte[] refreshBytes = new byte[length];
        refreshBytes[0] = 1;
        String refreshSecret = Base64.getEncoder().encodeToString(refreshBytes);
        JwtProperties properties = new JwtProperties(
                "Authorization",
                secret,
                refreshSecret,
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                "iced-latte",
                "iced-latte-client",
                "access-active",
                "refresh-active",
                null,
                null,
                null,
                null);

        JwtSigningKeys provider = new JwtSigningKeys(properties);

        assertThat(provider.get().getEncoded()).isEqualTo(Base64.getDecoder().decode(secret));
        assertThat(provider.getRefresh().getEncoded())
                .isEqualTo(Base64.getDecoder().decode(refreshSecret));
        assertThat(provider.get().getEncoded())
                .isNotEqualTo(provider.getRefresh().getEncoded());
        assertThat(JwtSigningKeys.algorithm(provider.get()).getName()).isEqualTo(algorithm);
        assertThat(provider.getKeyId()).isEqualTo("access-active");
        assertThat(provider.getRefreshKeyId()).isEqualTo("refresh-active");
    }

    @Test
    @DisplayName("resolves previous signing keys by kid during rotation")
    void resolvesPreviousSigningKeysByKid() {
        String secret = Base64.getEncoder().encodeToString(new byte[64]);
        byte[] refreshBytes = new byte[64];
        refreshBytes[0] = 1;
        String refreshSecret = Base64.getEncoder().encodeToString(refreshBytes);
        byte[] previousAccessBytes = new byte[64];
        previousAccessBytes[1] = 2;
        byte[] previousRefreshBytes = new byte[64];
        previousRefreshBytes[2] = 3;
        JwtProperties properties = new JwtProperties(
                "Authorization",
                secret,
                refreshSecret,
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                "iced-latte",
                "iced-latte-client",
                "access-active",
                "refresh-active",
                Base64.getEncoder().encodeToString(previousAccessBytes),
                Base64.getEncoder().encodeToString(previousRefreshBytes),
                "access-previous",
                "refresh-previous");

        JwtSigningKeys provider = new JwtSigningKeys(properties);

        assertThat(provider.resolveAccessVerificationKey("access-previous").getEncoded())
                .isEqualTo(previousAccessBytes);
        assertThat(provider.resolveRefreshVerificationKey("refresh-previous").getEncoded())
                .isEqualTo(previousRefreshBytes);
    }

    @Test
    void rejectsShortSigningKeys() {
        var properties = new JwtProperties(
                "Authorization",
                Base64.getEncoder().encodeToString(new byte[31]),
                Base64.getEncoder().encodeToString(new byte[32]),
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                "iced-latte",
                "iced-latte-client",
                null,
                null,
                null,
                null,
                null,
                null);
        assertThatThrownBy(() -> new JwtSigningKeys(properties))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("256 bits");
    }

    @Test
    @DisplayName("rejects identical access and refresh signing keys")
    void rejectsIdenticalSigningKeys() {
        String secret = Base64.getEncoder().encodeToString(new byte[64]);
        JwtProperties properties = new JwtProperties(
                "Authorization",
                secret,
                secret,
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                "iced-latte",
                "iced-latte-client",
                null,
                null,
                null,
                null,
                null,
                null);

        assertThatThrownBy(() -> new JwtSigningKeys(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be different");
    }
}
