package com.zufar.icedlatte.security.jwt.provider;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.jspecify.annotations.NonNull;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.zufar.icedlatte.security.api.SupportChatWebSocketTicketIssuer;
import com.zufar.icedlatte.security.jwt.config.JwtClaimNames;
import com.zufar.icedlatte.security.jwt.config.JwtProperties;
import com.zufar.icedlatte.security.jwt.config.JwtSigningKeys;
import com.zufar.icedlatte.security.jwt.exception.JwtTokenException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class JwtTokenProvider implements SupportChatWebSocketTicketIssuer {
    private final JwtSigningKeys jwtSigningKeys;
    private final JwtProperties jwtProperties;

    public String generateToken(final UserDetails userDetails, UUID sessionId) {
        return generateToken(Map.of(), userDetails, sessionId);
    }

    public String generateToken(final Map<String, Object> extraClaims, final UserDetails userDetails, UUID sessionId) {
        Map<String, Object> claims = new HashMap<>(extraClaims);
        claims.put(JwtClaimNames.JWT_ID, UUID.randomUUID().toString());
        claims.put(JwtClaimNames.TOKEN_PURPOSE, JwtClaimNames.ACCESS_TOKEN_PURPOSE);
        if (sessionId != null) {
            claims.put(JwtClaimNames.SESSION_ID, sessionId.toString());
        }
        return buildToken(
                claims, userDetails, jwtProperties.expiration(), jwtSigningKeys.get(), jwtSigningKeys.getKeyId());
    }

    public String generateRefreshToken(final UserDetails userDetails, UUID sessionId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimNames.JWT_ID, UUID.randomUUID().toString());
        claims.put(JwtClaimNames.TOKEN_PURPOSE, JwtClaimNames.REFRESH_TOKEN_PURPOSE);
        claims.put(JwtClaimNames.VERSION, 2);
        if (sessionId != null) {
            claims.put(JwtClaimNames.SESSION_ID, sessionId.toString());
        }
        return buildToken(
                claims,
                userDetails,
                jwtProperties.refreshExpiration(),
                jwtSigningKeys.getRefresh(),
                jwtSigningKeys.getRefreshKeyId());
    }

    @Override
    public @NonNull String issue(final @NonNull String email) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimNames.JWT_ID, UUID.randomUUID().toString());
        claims.put(JwtClaimNames.TOKEN_PURPOSE, JwtClaimNames.SUPPORT_CHAT_WEBSOCKET_TICKET_PURPOSE);
        return buildToken(claims, email, Duration.ofMinutes(2), jwtSigningKeys.get(), jwtSigningKeys.getKeyId());
    }

    private String buildToken(
            Map<String, Object> extraClaims,
            UserDetails userDetails,
            Duration expiration,
            SecretKey key,
            String keyId) {
        return buildToken(extraClaims, userDetails.getUsername(), expiration, key, keyId);
    }

    private String buildToken(
            Map<String, Object> extraClaims, String subject, Duration expiration, SecretKey key, String keyId) {
        try {
            Instant now = Instant.now();

            var claims = new JWTClaimsSet.Builder();
            extraClaims.forEach(claims::claim);
            var token = new SignedJWT(
                    new JWSHeader.Builder(JwtSigningKeys.algorithm(key))
                            .keyID(keyId)
                            .build(),
                    claims.subject(subject)
                            .issuer(jwtProperties.issuer())
                            .audience(jwtProperties.audience())
                            .issueTime(Date.from(now))
                            .expirationTime(Date.from(now.plus(expiration)))
                            .build());
            token.sign(new MACSigner(key));
            return token.serialize();
        } catch (JOSEException exception) {
            throw new JwtTokenException("Unable to issue token", exception);
        }
    }
}
