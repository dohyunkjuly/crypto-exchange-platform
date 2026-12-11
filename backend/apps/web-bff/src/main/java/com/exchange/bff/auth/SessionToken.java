package com.exchange.bff.auth;

import com.exchange.common.crypto.Sha256;
import java.security.SecureRandom;
import java.util.Base64;

public final class SessionToken {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final String raw;
    private final byte[] hash;

    private SessionToken(String raw, byte[] hash) {
        this.raw = raw;
        this.hash = hash;
    }

    public static SessionToken generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new SessionToken(raw, hash(raw));
    }

    public static byte[] hash(String rawToken) {
        return Sha256.of(rawToken);
    }

    public String raw() {
        return raw;
    }

    public byte[] hash() {
        return hash;
    }
}
