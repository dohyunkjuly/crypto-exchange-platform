package com.exchange.marketdata.candle;

/** Never rename a constant: the name is in every document and the code in every id. */
public enum Market {

    SPOT("spot"),
    FUTURES("futures");

    private final String code;

    Market(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public String candleCollection() {
        return code + "_market_candles";
    }

    public String tapeCollection() {
        return code + "_market_trades";
    }

    public String depthCollection() {
        return code + "_market_depth";
    }
}
