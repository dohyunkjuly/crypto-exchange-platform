package com.exchange.wallet.balance.exception;

public final class BalanceExceptions {

    private BalanceExceptions() {
    }

    public static class InsufficientBalanceException extends RuntimeException {

        private final Long userId;
        private final Long assetId;
        private final long requested;
        private final long available;

        public InsufficientBalanceException(Long userId, Long assetId, long requested, long available) {
            super("user " + userId + " asset " + assetId
                    + ": requested " + requested + ", available " + available);
            this.userId = userId;
            this.assetId = assetId;
            this.requested = requested;
            this.available = available;
        }

        public Long getUserId() {
            return userId;
        }

        public Long getAssetId() {
            return assetId;
        }

        public long getRequested() {
            return requested;
        }

        public long getAvailable() {
            return available;
        }
    }
}
