package com.exchange.wallet.asset.exception;

public final class AssetExceptions {

    private AssetExceptions() {
    }

    public static class AssetNotFoundException extends RuntimeException {

        public AssetNotFoundException(Object identifier) {
            super("No such asset: " + identifier);
        }
    }
}
