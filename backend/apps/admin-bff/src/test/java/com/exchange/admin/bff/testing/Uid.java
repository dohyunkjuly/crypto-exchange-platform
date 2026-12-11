package com.exchange.admin.bff.testing;

import java.util.concurrent.ThreadLocalRandom;

public final class Uid {

    private Uid() {
    }

    public static long next() {
        return ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L);
    }
}
