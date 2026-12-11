package com.exchange.spot.openapi.orders.dto;

import com.exchange.spot.order.dto.OrderView;
import java.time.Instant;

public record PlaceOrderResponse(String orderId, String clientOrderId, String symbol, String side,
                                 String orderType, String status, Instant transactTime) {
    public static PlaceOrderResponse of(OrderView order) {
        return new PlaceOrderResponse(order.orderId(), order.clientOrderId(), order.symbol(), order.side(),
                order.orderType(), order.status(), order.createdAt());
    }
}
