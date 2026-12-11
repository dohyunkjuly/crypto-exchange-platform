package com.exchange.bff.common.security;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.core.api.response.HttpApiResponse;
import com.exchange.user.eligibility.exception.EligibilityExceptions.EmailNotVerifiedException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.KycRequiredException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.AccountFrozenException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.MfaRequiredException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.TradingSuspendedException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class EligibilityExceptionAdvice {

    @ExceptionHandler(EmailNotVerifiedException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleEmailNotVerified(
            EmailNotVerifiedException e) {
        return respond(BffHttpErrorCode.EMAIL_NOT_VERIFIED, e.getMessage());
    }

    @ExceptionHandler(KycRequiredException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleKycRequired(KycRequiredException e) {
        return respond(BffHttpErrorCode.KYC_REQUIRED, e.getMessage());
    }

    @ExceptionHandler(MfaRequiredException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleMfaRequired(MfaRequiredException e) {
        return respond(BffHttpErrorCode.MFA_REQUIRED, e.getMessage());
    }

    @ExceptionHandler(AccountFrozenException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleFrozen(AccountFrozenException e) {
        return respond(BffHttpErrorCode.ACCOUNT_FROZEN, e.getMessage());
    }

    @ExceptionHandler(TradingSuspendedException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleTradingSuspended(TradingSuspendedException e) {
        return respond(BffHttpErrorCode.TRADING_NOT_AVAILABLE, BffHttpErrorCode.TRADING_NOT_AVAILABLE.getMessage());
    }

    private ResponseEntity<HttpApiResponse<Void>> respond(BffHttpErrorCode code, String message) {
        return ResponseEntity.status(code.getStatus()).body(HttpApiResponse.error(code, message));
    }
}
