package com.exchange.core.api.exception;

import com.exchange.core.api.error.CommonErrorCode;
import com.exchange.core.api.error.ErrorCode;
import com.exchange.core.api.error.HttpErrorCode;
import com.exchange.core.api.response.HttpApiResponse;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class HttpApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(HttpApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleApiException(ApiException e) {
        ErrorCode errorCode = e.getErrorCode();
        HttpStatus status = errorCode instanceof HttpErrorCode httpErrorCode
                ? httpErrorCode.getStatus()
                : HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status)
                .body(HttpApiResponse.error(errorCode, e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleValidation(
            MethodArgumentNotValidException e) {
        String message = Optional.ofNullable(e.getBindingResult().getFieldError())
                .map(FieldError::getDefaultMessage)
                .orElse(CommonErrorCode.VALIDATION_FAILED.getMessage());
        return validationFailed(message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleUnreadableBody(
            HttpMessageNotReadableException e) {
        return validationFailed("Malformed request body");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleTypeMismatch(
            MethodArgumentTypeMismatchException e) {
        return validationFailed("Invalid value for parameter '" + e.getName() + "'");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleMissingParameter(
            MissingServletRequestParameterException e) {
        return validationFailed("Parameter '" + e.getParameterName() + "' is required");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleNoSuchEndpoint(NoResourceFoundException e) {
        return ResponseEntity.status(CommonErrorCode.NOT_FOUND.getStatus())
                .body(HttpApiResponse.error(CommonErrorCode.NOT_FOUND));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<HttpApiResponse<Void>> handleMethodNotAllowed(
            HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(CommonErrorCode.METHOD_NOT_ALLOWED.getStatus())
                .body(HttpApiResponse.error(CommonErrorCode.METHOD_NOT_ALLOWED));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<HttpApiResponse<Void>> handleUnexpected(Exception e) {
        log.error("Unhandled exception", e);
        return ResponseEntity.status(CommonErrorCode.INTERNAL_SERVER_ERROR.getStatus())
                .body(HttpApiResponse.error(CommonErrorCode.INTERNAL_SERVER_ERROR));
    }

    private static ResponseEntity<HttpApiResponse<Void>> validationFailed(String message) {
        return ResponseEntity.status(CommonErrorCode.VALIDATION_FAILED.getStatus())
                .body(HttpApiResponse.error(CommonErrorCode.VALIDATION_FAILED, message));
    }
}
