package com.exchange.marketdata.stream.exception;

public final class StreamExceptions {

    private StreamExceptions() {
    }

    public static class InvalidGroupingException extends RuntimeException {
        public InvalidGroupingException(String message) {
            super(message);
        }
    }

    public static class InvalidIntervalException extends RuntimeException {
        public InvalidIntervalException(String interval) {
            super("Unknown interval: " + interval);
        }
    }
}
