package com.exchange.user.kyc.exception;

public final class KycExceptions {

    private KycExceptions() {
    }

    public static class KycAlreadyVerifiedException extends RuntimeException {

        public KycAlreadyVerifiedException() {
            super("This account is already verified");
        }
    }
}
