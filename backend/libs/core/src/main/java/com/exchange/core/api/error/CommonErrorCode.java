package com.exchange.core.api.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum CommonErrorCode implements HttpErrorCode {

    VALIDATION_FAILED(10000, HttpStatus.BAD_REQUEST, "Validation failed"),
    NOT_FOUND(10001, HttpStatus.NOT_FOUND, "No such endpoint"),
    METHOD_NOT_ALLOWED(10002, HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed on this endpoint"),

    INTERNAL_SERVER_ERROR(10099, HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error");

    private final int code;
    private final HttpStatus status;
    private final String message;

    CommonErrorCode(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }
}
