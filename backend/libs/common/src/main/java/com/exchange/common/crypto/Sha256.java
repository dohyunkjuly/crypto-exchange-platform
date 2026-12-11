package com.exchange.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** SHA-256, for high-entropy credentials that are only compared. A password must never come through here. */
public final class Sha256 {

    private Sha256() {
    }

    public static byte[] of(String value) {
        return of(value.getBytes(StandardCharsets.UTF_8));
    }

    public static byte[] of(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is a JDK-mandatory algorithm", e);
        }
    }
}
