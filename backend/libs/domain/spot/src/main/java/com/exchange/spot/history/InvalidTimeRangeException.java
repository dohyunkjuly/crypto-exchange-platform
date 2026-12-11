package com.exchange.spot.history;

public class InvalidTimeRangeException extends RuntimeException {

    public InvalidTimeRangeException() {
        super("from must be before to, and the range at most 90 days");
    }
}
