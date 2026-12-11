package com.exchange.marketdata.ticker;

import java.util.List;
import java.util.Optional;

public interface TickerSnapshot {

    List<Ticker> all();

    Optional<Ticker> of(String symbol);
}
