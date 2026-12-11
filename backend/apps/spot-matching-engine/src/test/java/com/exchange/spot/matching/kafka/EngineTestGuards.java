package com.exchange.spot.matching.kafka;

import java.net.InetSocketAddress;
import java.net.Socket;
import org.junit.jupiter.api.Assumptions;

final class EngineTestGuards {

    private static final int ENGINE_HEALTH_PORT = 8090;

    private EngineTestGuards() {
    }

    static void abortIfEngineAppIsRunning() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", ENGINE_HEALTH_PORT), 300);
        } catch (Exception notListening) {
            return;
        }
        Assumptions.abort("the matching engine is running and would process this test's commands "
                + "too -- run `docker compose stop spot-matching-engine` first");
    }
}
