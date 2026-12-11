package com.exchange.spot.stream;

import com.exchange.spot.order.dto.OrderView;
import com.exchange.common.money.Money;
import java.time.Instant;

public record OrderUpdateData(String orderId,
                              String symbol,
                              String status,
                              String executedQuantity,
                              String remainingQuantity,
                              String lastFillPrice,
                              String lastFillQuantity,
                              String rejectReason,
                              String cancelReason,
                              String clientOrderId,
                              Instant time,
                              OrderView order,
                              OrderAmendData amend) {

    public OrderUpdateData(String orderId, String symbol, String status, String executedQuantity,
                           String remainingQuantity, String lastFillPrice, String lastFillQuantity,
                           String rejectReason, String cancelReason, String clientOrderId,
                           Instant time, OrderView order) {
        this(orderId, symbol, status, executedQuantity, remainingQuantity, lastFillPrice,
                lastFillQuantity, rejectReason, cancelReason, clientOrderId, time, order, null);
    }

    public static OrderUpdateData of(String orderId, String symbol, String status,
                                     String clientOrderId, Instant time) {
        return new OrderUpdateData(orderId, symbol, status, null, null, null, null,
                null, null, clientOrderId, time, null);
    }

    public static String decimalOrNull(Long scaled) {
        return scaled == null ? null : Money.toDecimal(scaled);
    }
}
