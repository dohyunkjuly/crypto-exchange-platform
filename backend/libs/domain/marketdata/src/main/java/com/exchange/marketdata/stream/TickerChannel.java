package com.exchange.marketdata.stream;

import com.exchange.marketdata.ticker.Ticker;
import com.exchange.marketdata.ticker.TickerSnapshot;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class TickerChannel implements WsChannel {

    public static final String NAME = "ticker";

    private final TickerSnapshot tickers;

    public TickerChannel(TickerSnapshot tickers) {
        this.tickers = tickers;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Optional<WsMessage<?>> initialFrame(Subscription subscription) {
        return current(subscription.symbol()).map(TickerChannel::frameOf);
    }

    Optional<Ticker> current(String symbol) {
        return tickers.of(symbol);
    }

    static WsMessage<TickerData> frameOf(Ticker ticker) {
        return WsMessage.push(NAME, TickerData.of(ticker));
    }
}
