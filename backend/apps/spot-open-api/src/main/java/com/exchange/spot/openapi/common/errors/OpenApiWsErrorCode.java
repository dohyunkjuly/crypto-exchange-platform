package com.exchange.spot.openapi.common.errors;

import com.exchange.core.api.error.ErrorCode;
import lombok.Getter;

@Getter
public enum OpenApiWsErrorCode implements ErrorCode {
    MALFORMED_MESSAGE(70001, "Malformed message -- expected JSON"),
    SYMBOL_REQUIRED(70002, "A symbol is required"),
    UNKNOWN_ACTION(70003, "Unknown action -- use subscribe, unsubscribe or auth"),
    TOO_MANY_SUBSCRIPTIONS(70004, "Too many subscriptions on one connection"),
    UNKNOWN_CHANNEL(70005, "Unknown channel"),
    INVALID_INTERVAL(70006, "Unknown or missing interval"),
    INVALID_GROUPING(70007, "Unsupported price grouping for this market"),
    ALREADY_AUTHENTICATED(70008, "This connection is already authenticated"),
    MESSAGE_RATE_EXCEEDED(70009, "Too many messages on this connection"),
    TOO_MANY_CONNECTIONS(70010, "Too many connections"),
    INTERNAL_ERROR(70099, "Internal error");

    private final int code;
    private final String message;

    OpenApiWsErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
