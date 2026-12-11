package com.exchange.copy.order;

import com.exchange.spot.order.exception.OrderExceptions.EngineUnavailableException;
import com.exchange.spot.order.exception.OrderExceptions.MarketOrdersDisabledException;
import com.exchange.spot.order.exception.OrderExceptions.MarketUnavailableException;
import com.exchange.spot.order.exception.OrderExceptions.OrderLimitExceededException;
import com.exchange.spot.order.exception.OrderExceptions.SymbolNotTradingException;
import com.exchange.wallet.balance.exception.BalanceExceptions.InsufficientBalanceException;
import java.util.Optional;

public enum CopyOrderReason {
    NOTHING_TO_SELL,
    INSUFFICIENT_BALANCE,
    BELOW_MINIMUM,
    MARKET_CLOSED,
    ORDER_LIMIT,
    NOT_ELIGIBLE,
    NOT_FILLED,
    REJECTED,
    REFUSED,
    MARKET_PAUSED;

    /** Empty when the exception is not a refusal: an outage must be retried. */
    public static Optional<CopyOrderReason> ofRefusal(RuntimeException e) {
        if (e instanceof InsufficientBalanceException) {
            return Optional.of(INSUFFICIENT_BALANCE);
        }
        if (e instanceof SymbolNotTradingException || e instanceof MarketOrdersDisabledException
                || e instanceof MarketUnavailableException) {
            return Optional.of(MARKET_CLOSED);
        }
        if (e instanceof EngineUnavailableException) {
            return Optional.of(MARKET_PAUSED);
        }
        if (e instanceof OrderLimitExceededException) {
            return Optional.of(ORDER_LIMIT);
        }
        String thrownFrom = e.getClass().getPackageName();
        return thrownFrom.equals(SymbolNotTradingException.class.getPackageName())
                ? Optional.of(REFUSED) : Optional.empty();
    }
}
