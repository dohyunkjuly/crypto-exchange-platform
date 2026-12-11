package com.exchange.spot.trade.dto;

import com.exchange.spot.order.OrderType;
import java.time.Instant;
import java.util.UUID;

public record UserTrade(UUID tradeId,
                        String symbol,
                        UUID orderId,
                        OrderType orderType,
                        long price,
                        long quantity,
                        long quoteQuantity,
                        Side side,
                        boolean isMaker,
                        long fee,
                        String feeAsset,
                        Instant executedAt) {

    public enum Side {
        BUY, SELL
    }
}
