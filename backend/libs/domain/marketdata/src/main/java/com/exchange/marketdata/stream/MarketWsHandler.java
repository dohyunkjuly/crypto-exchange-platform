package com.exchange.marketdata.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

public class MarketWsHandler extends TextWebSocketHandler implements MarketFanout {

    private static final Logger log = LoggerFactory.getLogger(MarketWsHandler.class);

    private final ObjectMapper json;
    private final ProtocolErrors errors;
    private final SocketLimits limits;

    private final Map<String, WsChannel> channels;

    private final Map<String, Connection> connections = new ConcurrentHashMap<>();

    private final Map<Subscription, Set<Connection>> bySubscription = new ConcurrentHashMap<>();

    public MarketWsHandler(ObjectMapper json, ProtocolErrors errors, SocketLimits limits,
                           List<WsChannel> channels) {
        this.json = json;
        this.errors = errors;
        this.limits = limits;
        this.channels = channels.stream()
                .collect(Collectors.toUnmodifiableMap(c -> c.name().toLowerCase(java.util.Locale.ROOT), Function.identity()));
    }

    protected static class Connection {
        protected final WebSocketSession session;
        private final Set<Subscription> subscriptions = ConcurrentHashMap.newKeySet();

        protected Connection(WebSocketSession session) {
            this.session = session;
        }

        public String id() {
            return session.getId();
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        connections.put(session.getId(), newConnection(
                new ConcurrentWebSocketSessionDecorator(session, limits.sendTimeLimitMs(),
                        limits.sendBufferLimitBytes())));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Connection connection = connections.get(session.getId());
        if (connection == null) {
            return;
        }
        WsRequest request;
        try {
            request = json.readValue(message.getPayload(), WsRequest.class);
        } catch (IOException e) {
            send(connection, errors.malformed());
            return;
        }

        try {
            if (!beforeDispatch(connection, request)) {
                return;
            }
            dispatch(connection, request);
        } catch (SymbolRequired e) {
            send(connection, errors.symbolRequired(request.id()));
        } catch (Exception e) {
            send(connection, errors.render(request.id(), e));
        }
    }

    private void dispatch(Connection connection, WsRequest request) {
        switch (request.action()) {
            case "subscribe" -> { requireSymbol(connection, request); subscribe(connection, request); }
            case "unsubscribe" -> { requireSymbol(connection, request); unsubscribe(connection, request); }
            default -> {
                if (!handleAction(connection, request)) {
                    send(connection, errors.unknownAction(request.id(), request.action()));
                }
            }
        }
    }

    private void requireSymbol(Connection connection, WsRequest request) {
        if (request.symbol().isBlank()) {
            throw new SymbolRequired();
        }
    }

    private static final class SymbolRequired extends RuntimeException {
    }

    protected Connection newConnection(WebSocketSession session) {
        return new Connection(session);
    }

    protected boolean beforeDispatch(Connection connection, WsRequest request) {
        return true;
    }

    protected boolean handleAction(Connection connection, WsRequest request) {
        return false;
    }

    protected void sendTo(Connection connection, WsMessage<?> payload) {
        send(connection, payload);
    }

    protected java.util.Collection<Connection> openConnections() {
        return connections.values();
    }

    protected void close(Connection connection, CloseStatus status) {
        connections.remove(connection.session.getId());
        for (Subscription subscription : connection.subscriptions) {
            detach(connection, subscription);
        }
        try {
            connection.session.close(status);
        } catch (Exception ignored) {
        }
    }

    private void subscribe(Connection connection, WsRequest request) {
        WsChannel channel = channels.get(request.channel());
        if (channel == null) {
            send(connection, errors.unknownChannel(request.id(), request.channel()));
            return;
        }

        Subscription subscription = subscriptionFor(request, channel.name());
        channel.validate(subscription);

        if (!connection.subscriptions.contains(subscription)
                && connection.subscriptions.size() >= limits.maxSubscriptionsPerConnection()) {
            send(connection, errors.tooManySubscriptions(request.id()));
            return;
        }
        connection.subscriptions.add(subscription);
        bySubscription.computeIfAbsent(subscription, s -> ConcurrentHashMap.newKeySet())
                .add(connection);
        send(connection, WsMessage.reply(request.id(), "subscribed", dataFor(subscription)));

        channel.initialFrame(subscription).ifPresent(frame -> send(connection, frame));
    }

    private void unsubscribe(Connection connection, WsRequest request) {
        WsChannel channel = channels.get(request.channel());
        Subscription subscription = subscriptionFor(request, channel == null ? request.channel() : channel.name());
        connection.subscriptions.remove(subscription);
        detach(connection, subscription);
        send(connection, WsMessage.reply(request.id(), "unsubscribed", dataFor(subscription)));
    }

    private static Subscription subscriptionFor(WsRequest request, String channelName) {
        return new Subscription(channelName, request.symbol(), request.interval(),
                request.grouping());
    }

    private static SubscriptionData dataFor(Subscription subscription) {
        return new SubscriptionData(subscription.channel(), subscription.symbol(),
                subscription.interval(), subscription.grouping());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Connection connection = connections.remove(session.getId());
        if (connection == null) {
            return;
        }
        for (Subscription subscription : connection.subscriptions) {
            detach(connection, subscription);
        }
    }

    @Override
    public void broadcast(Subscription subscription, WsMessage<?> payload) {
        Set<Connection> watching = bySubscription.get(subscription);
        if (watching == null || watching.isEmpty()) {
            return;
        }
        TextMessage message;
        try {
            message = new TextMessage(json.writeValueAsString(payload));
        } catch (IOException e) {
            log.error("could not serialise a market WebSocket message for {}", subscription, e);
            return;
        }
        for (Connection connection : watching) {
            deliver(connection, message);
        }
    }

    @Scheduled(fixedDelayString = "${exchange.market-ws.heartbeat-ms:30000}")
    public void heartbeat() {
        for (Connection connection : connections.values()) {
            try {
                connection.session.sendMessage(new PingMessage());
            } catch (Exception e) {
                drop(connection, e);
            }
        }
    }

    private void deliver(Connection connection, TextMessage message) {
        try {
            connection.session.sendMessage(message);
        } catch (Exception e) {
            drop(connection, e);
        }
    }

    private void send(Connection connection, WsMessage<?> payload) {
        try {
            connection.session.sendMessage(new TextMessage(json.writeValueAsString(payload)));
        } catch (Exception e) {
            drop(connection, e);
        }
    }

    private void drop(Connection connection, Exception cause) {
        log.debug("dropping market WebSocket connection {}", connection.session.getId(), cause);
        connections.remove(connection.session.getId());
        for (Subscription subscription : connection.subscriptions) {
            detach(connection, subscription);
        }
        try {
            connection.session.close(CloseStatus.SESSION_NOT_RELIABLE);
        } catch (Exception ignored) {
        }
    }

    private void detach(Connection connection, Subscription subscription) {
        bySubscription.computeIfPresent(subscription, (s, watchers) -> {
            watchers.remove(connection);
            return watchers.isEmpty() ? null : watchers;
        });
    }

    @Override
    public Set<Subscription> watched(String channel) {
        Set<Subscription> matching = new HashSet<>();
        for (Subscription subscription : bySubscription.keySet()) {
            if (subscription.channel().equals(channel)) {
                matching.add(subscription);
            }
        }
        return matching;
    }

    public int subscriberCount(Subscription subscription) {
        Set<Connection> watching = bySubscription.get(subscription);
        return watching == null ? 0 : watching.size();
    }
}
