package com.exchange.spot.order.exception;

import com.exchange.spot.order.OrderStatus;
import java.util.UUID;

public final class OrderExceptions {

    private OrderExceptions() {
    }

    public static class AlgoOrderLimitExceededException extends RuntimeException {

        public AlgoOrderLimitExceededException() {
            super("Too many open conditional orders");
        }
    }

    public static class AmendPendingException extends RuntimeException {

        public AmendPendingException() {
            super("an amend of this order is still being processed");
        }
    }

    public static class EngineUnavailableException extends RuntimeException {

        public EngineUnavailableException() {
            super("Trading on this market is paused");
        }
    }

    public static class FieldNotAmendableException extends RuntimeException {

        public FieldNotAmendableException(String field, String why) {
            super(field + " cannot be amended: " + why);
        }
    }

    public static class FokWithExpireBothNotSupportedException extends RuntimeException {

        public FokWithExpireBothNotSupportedException() {
            super("EXPIRE_BOTH cannot be combined with FOK");
        }
    }

    public static class InvalidOrderTypeException extends RuntimeException {

        public InvalidOrderTypeException(String value) {
            super("orderType must be one of LIMIT, MARKET, STOP_LOSS, STOP_LOSS_LIMIT, TAKE_PROFIT, "
                    + "TAKE_PROFIT_LIMIT or LIMIT_MAKER, got '" + value + "'");
        }
    }

    public static class InvalidPriceException extends RuntimeException {

        public InvalidPriceException(String reason) {
            super(reason);
        }
    }

    public static class InvalidQuantityException extends RuntimeException {

        public InvalidQuantityException(String reason) {
            super(reason);
        }
    }

    public static class InvalidSelfTradePreventionModeException extends RuntimeException {

        public InvalidSelfTradePreventionModeException(String value) {
            super("selfTradePreventionMode must be one of EXPIRE_TAKER, EXPIRE_MAKER or EXPIRE_BOTH, "
                    + "got '" + value + "'");
        }
    }

    public static class InvalidSideException extends RuntimeException {

        public InvalidSideException(String value) {
            super("side must be BUY or SELL, got '" + value + "'");
        }
    }

    public static class InvalidStopPriceException extends RuntimeException {

        public InvalidStopPriceException(String reason) {
            super(reason);
        }
    }

    public static class InvalidTimeInForceException extends RuntimeException {

        public InvalidTimeInForceException(String value) {
            super("timeInForce must be one of GTC, IOC or FOK, got '" + value + "'");
        }
    }

    public static class InvalidTrailingDeltaException extends RuntimeException {

        public InvalidTrailingDeltaException() {
            super("trailingDeltaBps must be between 10 and 2000, and only on a conditional order");
        }
    }

    public static class ManualOrderNotAllowedException extends RuntimeException {

        public ManualOrderNotAllowedException(String message) {
            super(message);
        }
    }

    public static class MarketNotAllowedException extends RuntimeException {

        public MarketNotAllowedException(String message) {
            super(message);
        }
    }

    public static class MarketOrdersDisabledException extends RuntimeException {

        public MarketOrdersDisabledException() {
            super("Market orders are disabled for this symbol");
        }
    }

    public static class MarketUnavailableException extends RuntimeException {

        public MarketUnavailableException(String symbol) {
            super(symbol + " is not available right now");
        }
    }

    public static class NothingToAmendException extends RuntimeException {

        public NothingToAmendException() {
            super("the amend changes nothing");
        }
    }

    public static class NotionalOutOfRangeException extends RuntimeException {

        public NotionalOutOfRangeException() {
            super("Order notional is out of the symbol's allowed range");
        }
    }

    public static class OrderLimitExceededException extends RuntimeException {

        public OrderLimitExceededException() {
            super("Too many open orders");
        }
    }

    public static class OrderNotAmendableException extends RuntimeException {

        public OrderNotAmendableException(String reason) {
            super(reason);
        }
    }

    public static class OrderNotCancelableException extends RuntimeException {

        public OrderNotCancelableException(OrderStatus status) {
            super("Order is already " + status + " and cannot be canceled");
        }
    }

    /** One answer for "does not exist" and "belongs to somebody else", so order ids cannot be enumerated. */
    public static class OrderNotFoundException extends RuntimeException {

        public OrderNotFoundException(String clientOrderId) {
            super("No order with clientOrderId " + clientOrderId);
        }

        public OrderNotFoundException(UUID orderId) {
            super("No such order: " + orderId);
        }
    }

    public static class QuoteOrderQtyNotSupportedException extends RuntimeException {

        public QuoteOrderQtyNotSupportedException() {
            super("quoteOrderQty is not valid for this order");
        }
    }

    public static class QuoteOrderQtyRequiredException extends RuntimeException {

        public QuoteOrderQtyRequiredException() {
            super("A market-firing BUY requires quoteOrderQty");
        }
    }

    public static class StopOrdersDisabledException extends RuntimeException {

        public StopOrdersDisabledException() {
            super("Stop/take-profit orders are disabled for this symbol");
        }
    }

    public static class SymbolNotFoundException extends RuntimeException {

        public SymbolNotFoundException(String symbol) {
            super("No such symbol: " + symbol);
        }
    }

    public static class SymbolNotTradingException extends RuntimeException {

        public SymbolNotTradingException() {
            super("Symbol is not open for trading");
        }
    }

    public static class TimeInForceNotSupportedException extends RuntimeException {

        public TimeInForceNotSupportedException(String reason) {
            super(reason);
        }
    }
}
