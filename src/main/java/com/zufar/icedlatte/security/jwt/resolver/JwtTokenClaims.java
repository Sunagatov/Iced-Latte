package com.zufar.icedlatte.security.jwt.resolver;

import java.text.ParseException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.BadJWTException;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.ExpiredJWTException;
import com.zufar.icedlatte.security.jwt.config.JwtClaimNames;
import com.zufar.icedlatte.security.jwt.config.JwtProperties;
import com.zufar.icedlatte.security.jwt.config.JwtSigningKeys;
import com.zufar.icedlatte.security.jwt.exception.JwtTokenException;
import com.zufar.icedlatte.security.jwt.exception.JwtTokenExpiredException;

@Service
public class JwtTokenClaims {
    private final JwtSigningKeys keys;
    private final DefaultJWTClaimsVerifier<SecurityContext> access;
    private final DefaultJWTClaimsVerifier<SecurityContext> refresh;
    private final DefaultJWTClaimsVerifier<SecurityContext> ticket;

    public JwtTokenClaims(JwtSigningKeys keys, JwtProperties properties) {
        this.keys = keys;
        access = verifier(properties, JwtClaimNames.ACCESS_TOKEN_PURPOSE);
        refresh = verifier(properties, JwtClaimNames.REFRESH_TOKEN_PURPOSE);
        ticket = verifier(properties, JwtClaimNames.SUPPORT_CHAT_WEBSOCKET_TICKET_PURPOSE);
    }

    private static DefaultJWTClaimsVerifier<SecurityContext> verifier(JwtProperties properties, String purpose) {
        var expected = new JWTClaimsSet.Builder()
                .issuer(properties.issuer())
                .claim(JwtClaimNames.TOKEN_PURPOSE, purpose)
                .build();
        var verifier = new DefaultJWTClaimsVerifier<SecurityContext>(properties.audience(), expected, Set.of("exp"));
        verifier.setMaxClockSkew(0);
        return verifier;
    }

    public String extractAccessTokenEmail(final String token) {
        try {
            return extractEmail(accessTokenClaims(token), "Missing email in JWT token");
        } catch (JwtTokenExpiredException | JwtTokenException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new JwtTokenException("Failed to extract email from JWT token", ex);
        }
    }

    public Optional<UUID> extractAccessTokenSessionId(final String token) {
        try {
            return extractSessionId(accessTokenClaims(token));
        } catch (Exception _) {
            return Optional.empty();
        }
    }

    public String extractRefreshTokenEmail(final String token) {
        try {
            return extractEmail(refreshTokenClaims(token), "Refresh token has no subject");
        } catch (JwtTokenExpiredException | JwtTokenException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new JwtTokenException("Invalid refresh token", ex);
        }
    }

    public String extractSupportChatWebSocketTicketEmail(final String token) {
        try {
            return extractEmail(
                    supportChatWebSocketTicketClaims(token), "Support chat WebSocket ticket has no subject");
        } catch (JwtTokenExpiredException | JwtTokenException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new JwtTokenException("Invalid support chat WebSocket ticket", ex);
        }
    }

    public boolean isSessionManagedRefreshToken(final String token) {
        try {
            return refreshTokenClaims(token).getClaim(JwtClaimNames.VERSION) != null;
        } catch (Exception _) {
            return false;
        }
    }

    public Optional<UUID> extractRefreshTokenSessionId(final String token) {
        try {
            return extractSessionId(refreshTokenClaims(token));
        } catch (Exception _) {
            return Optional.empty();
        }
    }

    private String extractEmail(JWTClaimsSet claims, String missingEmailMessage) {
        return Optional.ofNullable(claims.getSubject())
                .filter(StringUtils::hasText)
                .orElseThrow(() -> new JwtTokenException(missingEmailMessage));
    }

    private Optional<UUID> extractSessionId(JWTClaimsSet claims) {
        String sessionId = (String) claims.getClaim(JwtClaimNames.SESSION_ID);
        return StringUtils.hasText(sessionId) ? Optional.of(UUID.fromString(sessionId)) : Optional.empty();
    }

    private JWTClaimsSet accessTokenClaims(String token) {
        return verify(token, access, keys::resolveAccessVerificationKey, keys.getPrevious());
    }

    private JWTClaimsSet refreshTokenClaims(String token) {
        return verify(token, refresh, keys::resolveRefreshVerificationKey, keys.getPreviousRefresh());
    }

    private JWTClaimsSet supportChatWebSocketTicketClaims(String token) {
        return verify(token, ticket, keys::resolveAccessVerificationKey, keys.getPrevious());
    }

    private static JWTClaimsSet verify(
            String token,
            DefaultJWTClaimsVerifier<SecurityContext> verifier,
            java.util.function.Function<String, SecretKey> resolveKey,
            SecretKey previous) {
        try {
            // Only signed tokens are part of this API. Never decrypt or decompress a payload.
            var signed = SignedJWT.parse(token);
            var header = signed.getHeader();
            if (header.getCustomParam("zip") != null || !header.isBase64URLEncodePayload()) {
                throw new JwtTokenException("Unsupported JWT encoding");
            }
            String keyId = header.getKeyID();
            // Only tokens issued before key IDs were introduced may try the previous key.
            boolean legacy = keyId == null && previous != null;
            if (!validSignature(signed, resolveKey.apply(keyId)) && !(legacy && validSignature(signed, previous))) {
                throw new JwtTokenException("Invalid JWT signature");
            }
            var claims = signed.getJWTClaimsSet();
            verifier.verify(claims, null);
            return claims;
        } catch (ExpiredJWTException ex) {
            throw new JwtTokenExpiredException(ex);
        } catch (ParseException | JOSEException | BadJWTException | IllegalArgumentException ex) {
            throw new JwtTokenException("Invalid JWT", ex);
        }
    }

    private static boolean validSignature(SignedJWT signed, SecretKey key) throws JOSEException {
        return JwtSigningKeys.algorithm(key).equals(signed.getHeader().getAlgorithm())
                && signed.verify(new MACVerifier(key));
    }
}
