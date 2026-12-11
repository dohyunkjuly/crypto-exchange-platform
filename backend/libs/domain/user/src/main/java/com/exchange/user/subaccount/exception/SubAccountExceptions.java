package com.exchange.user.subaccount.exception;

public final class SubAccountExceptions {

    private SubAccountExceptions() {
    }

    public static class NotAMasterAccountException extends RuntimeException {

        public NotAMasterAccountException(String message) {
            super(message);
        }
    }

    public static class SubAccountFrozenException extends RuntimeException {

        public SubAccountFrozenException(String message) {
            super(message);
        }
    }

    public static class SubAccountLimitReachedException extends RuntimeException {

        public SubAccountLimitReachedException(String message) {
            super(message);
        }
    }

    public static class SubAccountNotFoundException extends RuntimeException {

        public SubAccountNotFoundException(String message) {
            super(message);
        }
    }
}
