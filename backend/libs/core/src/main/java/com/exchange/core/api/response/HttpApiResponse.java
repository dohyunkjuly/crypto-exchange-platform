package com.exchange.core.api.response;

import com.exchange.core.api.error.ErrorCode;
import com.exchange.core.api.error.HttpErrorCode;

public record HttpApiResponse<T>(int status, int code, T data, String message) {

    public static <T> HttpApiResponse<T> success(int status, T data) {
        return new HttpApiResponse<>(status, 0, data, "OK");
    }

    public static HttpApiResponse<Void> error(ErrorCode errorCode, String message) {
        int status = errorCode instanceof HttpErrorCode httpErrorCode
                ? httpErrorCode.getStatus().value()
                : 500;
        return new HttpApiResponse<>(status, errorCode.getCode(), null, message);
    }

    public static HttpApiResponse<Void> error(ErrorCode errorCode) {
        return error(errorCode, errorCode.getMessage());
    }
}
