package com.exchange.user.eligibility.exception;

import com.exchange.user.kyc.KycLevel;
import lombok.Getter;

public final class EligibilityExceptions {

    private EligibilityExceptions() {
    }

    public static class AccountFrozenException extends RuntimeException {

        public AccountFrozenException() {
            super("account is frozen");
        }
    }

    public static class EmailNotVerifiedException extends RuntimeException {

        public EmailNotVerifiedException() {
            super("Confirm your email address before continuing");
        }
    }

    @Getter
    public static class KycRequiredException extends RuntimeException {

        private final KycLevel requiredLevel;

        public KycRequiredException(KycLevel requiredLevel) {
            super("Identity verification level " + requiredLevel + " is required");
            this.requiredLevel = requiredLevel;
        }
    }

    public static class MfaRequiredException extends RuntimeException {

        public MfaRequiredException() {
            super("Two-factor authentication must be enabled for this action");
        }
    }

    /** Trading suspended by an admin, here or on the master. Apps answer neutrally: the customer is never told. */
    public static class TradingSuspendedException extends RuntimeException {

        public TradingSuspendedException() {
            super("trading is not available on this account");
        }
    }
}
