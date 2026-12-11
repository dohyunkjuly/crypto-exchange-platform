package com.exchange.core.api.error;

/** Codes are each app's own and stay disjoint within one app, across enums (docs/reference/error-codes.md). */
public interface ErrorCode {

    int getCode();

    String getMessage();
}
