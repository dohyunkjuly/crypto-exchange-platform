package com.exchange.marketdata.stream;

import com.exchange.marketdata.candle.Candle;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class KlinePublisher {

    private final KlineChannel channel;
    private final MarketFanout sockets;

    private final Map<String, Long> published = new ConcurrentHashMap<>();

    public KlinePublisher(KlineChannel channel, MarketFanout sockets) {
        this.channel = channel;
        this.sockets = sockets;
    }

    @Scheduled(fixedDelayString = "${exchange.market-ws.kline-interval-ms:500}")
    public void publish() {
        Set<Subscription> watched = sockets.watched(KlineChannel.NAME);
        published.keySet().removeIf(key -> watched.stream().noneMatch(
                subscription -> key.startsWith(prefix(subscription))));

        for (Subscription subscription : watched) {
            for (Candle candle : channel.recent(subscription)) {
                broadcastIfMoved(subscription, candle);
            }
        }
    }

    private void broadcastIfMoved(Subscription subscription, Candle candle) {
        String key = prefix(subscription) + candle.getOpenTime().toEpochMilli();
        Long last = published.get(key);
        if (last != null && last.longValue() == candle.getLastSequence()) {
            return;
        }
        published.put(key, candle.getLastSequence());
        sockets.broadcast(subscription, channel.frameOf(candle));
    }

    private static String prefix(Subscription subscription) {
        return subscription.symbol() + ":" + subscription.interval() + ":";
    }
}
