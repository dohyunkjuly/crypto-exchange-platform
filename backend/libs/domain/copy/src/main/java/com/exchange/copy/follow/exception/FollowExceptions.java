package com.exchange.copy.follow.exception;

public final class FollowExceptions {

    private FollowExceptions() {
    }

    public static class AlreadyFollowingException extends RuntimeException {

        public AlreadyFollowingException(String message) {
            super(message);
        }
    }

    public static class CopyAmountTooSmallException extends RuntimeException {

        public CopyAmountTooSmallException(String message) {
            super(message);
        }
    }

    public static class CopyBalanceBelowMinimumException extends RuntimeException {

        public CopyBalanceBelowMinimumException(String message) {
            super(message);
        }
    }

    public static class CopyLimitReachedException extends RuntimeException {

        public CopyLimitReachedException(String message) {
            super(message);
        }
    }

    public static class FollowNotActiveException extends RuntimeException {

        public FollowNotActiveException(String message) {
            super(message);
        }
    }

    public static class FollowNotFoundException extends RuntimeException {

        public FollowNotFoundException(String message) {
            super(message);
        }
    }

    public static class SelfFollowException extends RuntimeException {

        public SelfFollowException(String message) {
            super(message);
        }
    }
}
