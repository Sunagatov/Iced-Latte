package com.zufar.icedlatte.security.jwt.exception;

public final class JwtTokenExpiredException extends RuntimeException {
    public JwtTokenExpiredException(Throwable cause) {
        super("Authentication token has expired.", cause);
    }
}
