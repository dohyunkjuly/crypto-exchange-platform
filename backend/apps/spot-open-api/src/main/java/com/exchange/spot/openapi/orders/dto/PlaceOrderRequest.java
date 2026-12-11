package com.exchange.spot.openapi.orders.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record PlaceOrderRequest(@NotBlank String symbol,
                                @NotBlank @Schema(allowableValues = {"BUY", "SELL"}) String side,
                                @NotBlank @Schema(allowableValues = {"LIMIT", "MARKET", "STOP_LOSS",
                                        "STOP_LOSS_LIMIT", "TAKE_PROFIT", "TAKE_PROFIT_LIMIT",
                                        "LIMIT_MAKER"}) String orderType,
                                @Schema(allowableValues = {"GTC", "IOC", "FOK"}) String timeInForce,
                                String price,
                                String stopPrice,
                                String quantity,
                                String quoteOrderQty,
                                String clientOrderId,
                                @Schema(allowableValues = {"EXPIRE_TAKER", "EXPIRE_MAKER", "EXPIRE_BOTH"})
                                String selfTradePreventionMode,
                                Integer trailingDeltaBps) {
}
