package com.exchange.copy.leader.exception;

public final class LeaderExceptions {

    private LeaderExceptions() {
    }

    public static class AlreadyLeaderException extends RuntimeException {

        public AlreadyLeaderException(String message) {
            super(message);
        }
    }

    public static class DisplayNameTakenException extends RuntimeException {

        public DisplayNameTakenException(String message) {
            super(message);
        }
    }

    public static class LeadAccountNotFlatException extends RuntimeException {

        public LeadAccountNotFlatException(String message) {
            super(message);
        }
    }

    public static class LeadAmountOutOfRangeException extends RuntimeException {

        public LeadAmountOutOfRangeException(String message) {
            super(message);
        }
    }

    public static class LeadBalanceBelowMinimumException extends RuntimeException {

        public LeadBalanceBelowMinimumException(String message) {
            super(message);
        }
    }

    public static class LeaderNotAcceptingException extends RuntimeException {

        public LeaderNotAcceptingException(String message) {
            super(message);
        }
    }

    public static class LeaderNotFoundException extends RuntimeException {

        public LeaderNotFoundException(String message) {
            super(message);
        }
    }

    public static class LeaderStatusException extends RuntimeException {

        public LeaderStatusException(String message) {
            super(message);
        }
    }

    public static class NotALeaderException extends RuntimeException {

        public NotALeaderException(String message) {
            super(message);
        }
    }
}
