package com.exchange.bff.auth;

import java.time.Duration;
import java.time.Instant;
import org.springframework.http.ResponseCookie;

public final class SessionCookies {

    public static final String COOKIE_NAME = "session";

    private SessionCookies() {
    }

    public static ResponseCookie set(String rawToken, Instant expiresAt) {
        return ResponseCookie.from(COOKIE_NAME, rawToken)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.between(Instant.now(), expiresAt))
                .build();
    }

    public static ResponseCookie clear() {
        return ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();
    }
}
