package com.exchange.bff.auth.google;

public class InvalidGoogleTokenException extends RuntimeException {

    public InvalidGoogleTokenException(String message, Throwable cause) {
        super(message, cause);
    }

    public InvalidGoogleTokenException(String message) {
        super(message);
    }
}
