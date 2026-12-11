package com.exchange.user.mfa.exception;

public final class MfaExceptions {

    private MfaExceptions() {
    }

    /** Wrong, expired or already spent, in one exception: telling which is what a guessing attack needs. */
    public static class InvalidMfaCodeException extends RuntimeException {

        public InvalidMfaCodeException() {
            super("Invalid or expired verification code");
        }
    }

    public static class MfaAlreadyEnabledException extends RuntimeException {

        public MfaAlreadyEnabledException() {
            super("Two-factor authentication is already enabled");
        }
    }

    public static class MfaEnrolmentNotStartedException extends RuntimeException {

        public MfaEnrolmentNotStartedException() {
            super("No two-factor enrolment is in progress");
        }
    }

    public static class MfaNotEnabledException extends RuntimeException {

        public MfaNotEnabledException() {
            super("Two-factor authentication is not enabled on this account");
        }
    }
}
