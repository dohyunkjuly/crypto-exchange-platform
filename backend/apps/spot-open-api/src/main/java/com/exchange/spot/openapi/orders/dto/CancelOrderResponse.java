package com.exchange.spot.openapi.orders.dto;

public record CancelOrderResponse(String orderId, String status) {
    public static CancelOrderResponse canceling(String orderId) {
        return new CancelOrderResponse(orderId, "CANCELING");
    }
}
