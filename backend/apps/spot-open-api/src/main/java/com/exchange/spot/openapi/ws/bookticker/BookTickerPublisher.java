package com.exchange.spot.openapi.ws.bookticker;

import com.exchange.marketdata.stream.MarketFanout;
import com.exchange.marketdata.stream.Subscription;
import com.exchange.spot.openapi.markets.dto.BookTickerView;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BookTickerPublisher {

    private final BookTickerChannel channel;
    private final MarketFanout sockets;

    private final Map<String, List<String>> published = new ConcurrentHashMap<>();

    public BookTickerPublisher(BookTickerChannel channel, MarketFanout sockets) {
        this.channel = channel;
        this.sockets = sockets;
    }

    @Scheduled(fixedDelayString = "${exchange.market-ws.depth-interval-ms:100}")
    public void publish() {
        Map<String, List<Subscription>> bySymbol = sockets.watched(BookTickerChannel.NAME).stream()
                .collect(Collectors.groupingBy(Subscription::symbol));
        published.keySet().retainAll(bySymbol.keySet());

        bySymbol.forEach((symbol, watching) -> {
            BookTickerView view = channel.current(symbol);
            List<String> top = topOf(view);
            if (!top.equals(published.put(symbol, top))) {
                watching.forEach(subscription -> sockets.broadcast(subscription, BookTickerChannel.frameOf(view)));
            }
        });
    }

    private static List<String> topOf(BookTickerView view) {
        return List.of(String.valueOf(view.bidPrice()), String.valueOf(view.bidQuantity()),
                String.valueOf(view.askPrice()), String.valueOf(view.askQuantity()));
    }
}
