package com.exchange.bff.trade.dto;

import com.exchange.common.money.Money;
import com.exchange.spot.trade.dto.UserTrade;
import java.time.Instant;
import java.util.UUID;

public record MyTradeView(UUID tradeId,
                          String symbol,
                          UUID orderId,
                          String orderType,
                          String price,
                          String quantity,
                          String quoteQuantity,
                          String side,
                          boolean isMaker,
                          String fee,
                          String feeAsset,
                          Instant time) {

    public static MyTradeView of(UserTrade trade) {
        return new MyTradeView(trade.tradeId(),
                trade.symbol(),
                trade.orderId(),
                trade.orderType() == null ? null : trade.orderType().name(),
                Money.toDecimal(trade.price()),
                Money.toDecimal(trade.quantity()),
                Money.toDecimal(trade.quoteQuantity()),
                trade.side().name(),
                trade.isMaker(),
                Money.toDecimal(trade.fee()),
                trade.feeAsset(),
                trade.executedAt());
    }
}
