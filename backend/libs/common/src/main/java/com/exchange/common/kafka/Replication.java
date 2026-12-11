package com.exchange.common.kafka;

/** Applies when a topic is created: raising it later is a partition reassignment. */
public final class Replication {

    public static final String FACTOR = "${KAFKA_REPLICATION_FACTOR:1}";

    private Replication() {
    }

    public static int minInSync(int replicationFactor) {
        return Math.max(1, replicationFactor - 1);
    }
}
