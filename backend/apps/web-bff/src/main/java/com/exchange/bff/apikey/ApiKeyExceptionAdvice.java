package com.exchange.bff.apikey;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.core.api.response.HttpApiResponse;
import com.exchange.user.apikey.exception.ApiKeyExceptions.ApiKeyNotFoundException;
import com.exchange.user.apikey.exception.ApiKeyExceptions.WithdrawalRequiresAllowlistException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiKeyExceptionAdvice {

    @ExceptionHandler(WithdrawalRequiresAllowlistException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleWithdrawalRequiresAllowlist(
            WithdrawalRequiresAllowlistException e) {
        return respond(BffHttpErrorCode.WITHDRAWAL_REQUIRES_ALLOWLIST, e.getMessage());
    }

    @ExceptionHandler(ApiKeyNotFoundException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleApiKeyNotFound(ApiKeyNotFoundException e) {
        return respond(BffHttpErrorCode.API_KEY_NOT_FOUND, e.getMessage());
    }

    private ResponseEntity<HttpApiResponse<Void>> respond(BffHttpErrorCode code, String message) {
        return ResponseEntity.status(code.getStatus()).body(HttpApiResponse.error(code, message));
    }
}
