package com.exchange.marketdata.stream;

import com.exchange.common.money.Money;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TradeExecuted;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

public record TradeData(String symbol,
                        long sequence,
                        String price,
                        String quantity,
                        String quoteQuantity,
                        String takerSide,
                        Instant time) {

    public static TradeData of(Event event) {
        TradeExecuted trade = event.getTradeExecuted();
        return new TradeData(event.getSymbol(),
                event.getSequence(),
                Money.toDecimal(trade.getPrice()),
                Money.toDecimal(trade.getQuantity()),
                Money.toDecimal(trade.getQuoteQuantity()),
                trade.getTakerSide() == Side.SIDE_BUY ? "BUY" : "SELL",
                Instant.EPOCH.plus(event.getTimestampUs(), ChronoUnit.MICROS));
    }
}
