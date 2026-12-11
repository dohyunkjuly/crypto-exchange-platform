package com.exchange.marketdata.stream;

import com.exchange.marketdata.depth.Depth;
import com.exchange.marketdata.depth.DepthService;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DepthPublisher {

    private final DepthChannel channel;
    private final MarketFanout sockets;

    private final Map<String, Long> published = new ConcurrentHashMap<>();

    public DepthPublisher(DepthChannel channel, MarketFanout sockets) {
        this.channel = channel;
        this.sockets = sockets;
    }

    @Scheduled(fixedDelayString = "${exchange.market-ws.depth-interval-ms:100}")
    public void publish() {
        Map<String, List<Subscription>> bySymbol = sockets.watched(DepthChannel.NAME).stream()
                .collect(Collectors.groupingBy(Subscription::symbol));

        published.keySet().retainAll(bySymbol.keySet());

        bySymbol.forEach(this::publishSymbol);
    }

    private void publishSymbol(String symbol, List<Subscription> watching) {
        Set<Long> groupings = watching.stream()
                .map(Subscription::grouping)
                .filter(grouping -> !grouping.isEmpty())
                .map(DepthChannel::parse)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        boolean wantUngrouped = watching.stream()
                .anyMatch(subscription -> subscription.grouping().isEmpty());

        DepthService.Views views = channel
                .currentViews(groupings, wantUngrouped, symbol)
                .orElse(null);
        if (views == null || views.any() == null || alreadySent(symbol, views.any())) {
            return;
        }
        published.put(symbol, views.any().lastSequence());

        for (Subscription subscription : watching) {
            Depth view = subscription.grouping().isEmpty()
                    ? views.ungrouped()
                    : views.grouped().get(DepthChannel.parse(subscription.grouping()));
            if (view != null) {
                sockets.broadcast(subscription, DepthChannel.frameOf(view));
            }
        }
    }

    private boolean alreadySent(String symbol, Depth book) {
        Long last = published.get(symbol);
        return last != null && last.longValue() == book.lastSequence();
    }
}
