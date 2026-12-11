package com.exchange.bff.kyc;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.core.api.response.HttpApiResponse;
import com.exchange.user.kyc.exception.KycExceptions.KycAlreadyVerifiedException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class KycExceptionAdvice {

    @ExceptionHandler(KycAlreadyVerifiedException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleAlreadyVerified(
            KycAlreadyVerifiedException e) {
        return ResponseEntity.status(BffHttpErrorCode.KYC_ALREADY_VERIFIED.getStatus())
                .body(HttpApiResponse.error(BffHttpErrorCode.KYC_ALREADY_VERIFIED,
                        e.getMessage()));
    }
}
