package com.exchange.bff.market.dto;

import com.exchange.common.money.Money;
import com.exchange.marketdata.tape.PublicTrade;
import java.time.Instant;

public record TradeView(long sequence,
                        String price,
                        String quantity,
                        String quoteQuantity,
                        String takerSide,
                        Instant time) {

    public static TradeView of(PublicTrade trade) {
        return new TradeView(trade.sequence(),
                Money.toDecimal(trade.price()),
                Money.toDecimal(trade.quantity()),
                Money.toDecimal(trade.quoteQuantity()),
                trade.takerSide(),
                trade.executedAt());
    }
}
