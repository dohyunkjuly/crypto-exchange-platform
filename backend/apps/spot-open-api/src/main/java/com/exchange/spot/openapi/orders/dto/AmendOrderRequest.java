package com.exchange.spot.openapi.orders.dto;

public record AmendOrderRequest(String price, String stopPrice, String quantity, String quoteOrderQty) {
}
