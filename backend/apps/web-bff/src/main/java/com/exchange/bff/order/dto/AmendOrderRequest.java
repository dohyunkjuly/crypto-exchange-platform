package com.exchange.bff.order.dto;

/** An absent field keeps its value. {@code quantity} is the new TOTAL size (docs/reference/order-types.md). */
public record AmendOrderRequest(String price, String stopPrice, String quantity, String quoteOrderQty) {
}
