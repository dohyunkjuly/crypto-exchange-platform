package com.exchange.bff.common.errors;

import com.exchange.core.api.error.ErrorCode;
import lombok.Getter;

@Getter
public enum BffWsErrorCode implements ErrorCode {

    MALFORMED_MESSAGE(70001, "Malformed message -- expected JSON"),
    SYMBOL_REQUIRED(70002, "A symbol is required"),
    UNKNOWN_ACTION(70003, "Unknown action -- use subscribe or unsubscribe"),
    TOO_MANY_SUBSCRIPTIONS(70004, "Too many subscriptions on one connection"),
    UNKNOWN_CHANNEL(70005, "Unknown channel"),
    INVALID_INTERVAL(70006, "Unknown or missing interval"),
    INVALID_GROUPING(70007, "Unsupported price grouping for this market"),
    INTERNAL_ERROR(70099, "Internal error");

    private final int code;
    private final String message;

    BffWsErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
