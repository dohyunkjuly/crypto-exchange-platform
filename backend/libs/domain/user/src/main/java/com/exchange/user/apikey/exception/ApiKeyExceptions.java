package com.exchange.user.apikey.exception;

public final class ApiKeyExceptions {

    private ApiKeyExceptions() {
    }

    /** The same failure for a missing key and another user's, so a caller cannot probe which key ids exist. */
    public static class ApiKeyNotFoundException extends RuntimeException {

        public ApiKeyNotFoundException() {
            super("No such API key");
        }
    }

    public static class WithdrawalRequiresAllowlistException extends RuntimeException {

        public WithdrawalRequiresAllowlistException() {
            super("A withdrawal-capable key needs an IP allowlist");
        }
    }
}
