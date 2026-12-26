package com.exchange.spot.openapi.ws.bookticker;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.DepthService;
import com.exchange.marketdata.stream.Subscription;
import com.exchange.marketdata.stream.WsChannel;
import com.exchange.marketdata.stream.WsMessage;
import com.exchange.spot.openapi.markets.dto.BookTickerView;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class BookTickerChannel implements WsChannel {

    public static final String NAME = "bookTicker";

    private final DepthService depth;

    public BookTickerChannel(DepthService depth) {
        this.depth = depth;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Optional<WsMessage<?>> initialFrame(Subscription subscription) {
        return Optional.of(frameOf(current(subscription.symbol())));
    }

    BookTickerView current(String symbol) {
        return depth.of(Market.SPOT, symbol, 1).map(BookTickerView::of)
                .orElseGet(() -> BookTickerView.empty(symbol));
    }

    static WsMessage<BookTickerView> frameOf(BookTickerView view) {
        return WsMessage.push(NAME, view);
    }
}
