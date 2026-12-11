package com.exchange.bff.mfa;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.core.api.response.HttpApiResponse;
import com.exchange.user.mfa.exception.MfaExceptions.InvalidMfaCodeException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaAlreadyEnabledException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaEnrolmentNotStartedException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaNotEnabledException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class MfaExceptionAdvice {

    @ExceptionHandler(InvalidMfaCodeException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleInvalidCode(InvalidMfaCodeException e) {
        return respond(BffHttpErrorCode.INVALID_MFA_CODE, e.getMessage());
    }

    @ExceptionHandler(MfaAlreadyEnabledException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleAlreadyEnabled(
            MfaAlreadyEnabledException e) {
        return respond(BffHttpErrorCode.MFA_ALREADY_ENABLED, e.getMessage());
    }

    @ExceptionHandler(MfaNotEnabledException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleNotEnabled(MfaNotEnabledException e) {
        return respond(BffHttpErrorCode.MFA_NOT_ENABLED, e.getMessage());
    }

    @ExceptionHandler(MfaEnrolmentNotStartedException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleEnrolmentNotStarted(
            MfaEnrolmentNotStartedException e) {
        return respond(BffHttpErrorCode.MFA_ENROLMENT_NOT_STARTED, e.getMessage());
    }

    private ResponseEntity<HttpApiResponse<Void>> respond(BffHttpErrorCode code, String message) {
        return ResponseEntity.status(code.getStatus()).body(HttpApiResponse.error(code, message));
    }
}
