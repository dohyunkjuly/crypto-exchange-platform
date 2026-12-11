package com.exchange.marketdata.stream;

import com.exchange.marketdata.ticker.Ticker;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TickerPublisher {

    private final TickerChannel channel;
    private final MarketFanout sockets;

    private final Map<String, Ticker> published = new ConcurrentHashMap<>();

    public TickerPublisher(TickerChannel channel, MarketFanout sockets) {
        this.channel = channel;
        this.sockets = sockets;
    }

    @Scheduled(fixedDelayString = "${exchange.market-ws.ticker-interval-ms:2000}")
    public void publish() {
        Set<Subscription> watched = sockets.watched(TickerChannel.NAME);
        Set<String> symbols = watched.stream()
                .map(Subscription::symbol)
                .collect(java.util.stream.Collectors.toSet());
        published.keySet().retainAll(symbols);

        for (Subscription subscription : watched) {
            channel.current(subscription.symbol())
                    .filter(ticker -> hasChanged(subscription.symbol(), ticker))
                    .ifPresent(ticker -> {
                        published.put(subscription.symbol(), ticker);
                        sockets.broadcast(subscription, TickerChannel.frameOf(ticker));
                    });
        }
    }

    private boolean hasChanged(String symbol, Ticker ticker) {
        return !ticker.equals(published.get(symbol));
    }
}
