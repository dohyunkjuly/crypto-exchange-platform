package com.exchange.bff.userws;

import com.exchange.bff.auth.AuthService;
import com.exchange.marketdata.stream.WsMessage;
import com.exchange.spot.stream.UserFanout;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
public class UserWsHandler extends TextWebSocketHandler implements UserFanout {

    private static final Logger log = LoggerFactory.getLogger(UserWsHandler.class);

    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 256 * 1024;

    private final ObjectMapper json;
    private final AuthService authService;

    private final Map<Long, Set<Connection>> byUser = new ConcurrentHashMap<>();

    public UserWsHandler(ObjectMapper json, AuthService authService) {
        this.json = json;
        this.authService = authService;
    }

    private record Connection(Long userId, String rawSessionToken, WebSocketSession session) {
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long userId = (Long) session.getAttributes()
                .get(UserWsHandshakeInterceptor.USER_ID_ATTRIBUTE);
        if (userId == null) {
            close(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        // sendMessage is not thread-safe: Kafka and heartbeat threads both send, so wrapping is not optional.
        Connection connection = new Connection(userId,
                (String) session.getAttributes()
                        .get(UserWsHandshakeInterceptor.SESSION_TOKEN_ATTRIBUTE),
                new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS,
                        SEND_BUFFER_LIMIT_BYTES));
        byUser.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet()).add(connection);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        detach(session.getId());
    }

    @Override
    public void sendTo(Long userId, WsMessage<?> payload) {
        Set<Connection> connections = byUser.get(userId);
        if (connections == null || connections.isEmpty()) {
            return;
        }
        TextMessage message;
        try {
            message = new TextMessage(json.writeValueAsString(payload));
        } catch (IOException e) {
            log.error("could not serialise a user WebSocket message for user {}", userId, e);
            return;
        }
        for (Connection connection : connections) {
            deliver(connection, message);
        }
    }

    /** Also closes sockets whose session ended: the handshake checks once, and a logout must stop the stream. */
    @Scheduled(fixedDelayString = "${exchange.user-ws.heartbeat-ms:30000}")
    public void heartbeat() {
        for (Set<Connection> connections : byUser.values()) {
            for (Connection connection : connections) {
                if (connection.rawSessionToken() == null
                        || authService.validateSession(connection.rawSessionToken()).isEmpty()) {
                    log.debug("closing a user socket whose session is no longer valid");
                    drop(connection, CloseStatus.POLICY_VIOLATION);
                    continue;
                }
                try {
                    connection.session().sendMessage(new PingMessage());
                } catch (Exception e) {
                    drop(connection, CloseStatus.SESSION_NOT_RELIABLE);
                }
            }
        }
    }

    private void deliver(Connection connection, TextMessage message) {
        try {
            connection.session().sendMessage(message);
        } catch (Exception e) {
            log.debug("dropping user WebSocket connection {}", connection.session().getId(), e);
            drop(connection, CloseStatus.SESSION_NOT_RELIABLE);
        }
    }

    private void drop(Connection connection, CloseStatus status) {
        detach(connection.session().getId());
        close(connection.session(), status);
    }

    private static void close(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (Exception ignored) {
        }
    }

    private void detach(String sessionId) {
        byUser.forEach((userId, connections) -> {
            connections.removeIf(connection -> connection.session().getId().equals(sessionId));
            byUser.computeIfPresent(userId, (id, remaining) ->
                    remaining.isEmpty() ? null : remaining);
        });
    }

    int connectionCount(Long userId) {
        Set<Connection> connections = byUser.get(userId);
        return connections == null ? 0 : connections.size();
    }
}
