package com.exchange.admin.bff.orders.dto;

import java.time.Instant;
import java.util.List;

public final class OrderViews {

    private OrderViews() {
    }

    public record Row(String id, String symbol, String base, String quote, Long userId, String userEmail, String side,
                      String type, String status, String price, String stopPrice, String quantity,
                      String quoteOrderQty, String filled, String quoteFilled, String clientOrderId,
                      Instant createdAt, Instant updatedAt) {
    }

    public record Page_(List<Row> items, long total, int page, int size) {
    }

    public record Fill(String tradeId, String price, String quantity, String quoteQuantity, boolean maker,
                       String fee, String feeAsset, Instant executedAt) {
    }

    public record Detail(Row order, List<Fill> fills) {
    }
}
