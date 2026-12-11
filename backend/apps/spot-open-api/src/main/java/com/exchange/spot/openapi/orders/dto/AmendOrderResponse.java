package com.exchange.spot.openapi.orders.dto;

public record AmendOrderResponse(String orderId, String status) {
    public static AmendOrderResponse amending(String orderId) {
        return new AmendOrderResponse(orderId, "AMENDING");
    }
}
