package com.exchange.common.id;

import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

public final class Ulid {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Ulid() {
    }

    public static UUID randomUuid() {
        long timestampMs = System.currentTimeMillis() & 0xFFFF_FFFF_FFFFL;
        byte[] randomBytes = new byte[10];
        RANDOM.nextBytes(randomBytes);

        long msb = (timestampMs << 16)
                | ((randomBytes[0] & 0xFFL) << 8)
                | (randomBytes[1] & 0xFFL);
        long lsb = ByteBuffer.wrap(randomBytes, 2, 8).getLong();

        return new UUID(msb, lsb);
    }

    public static UUID floor(Instant at) {
        return new UUID((at.toEpochMilli() & 0xFFFF_FFFF_FFFFL) << 16, 0L);
    }

    public static byte[] toBytes(UUID uuid) {
        return ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits())
                .array();
    }

    public static UUID toUuid(byte[] bytes) {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}
