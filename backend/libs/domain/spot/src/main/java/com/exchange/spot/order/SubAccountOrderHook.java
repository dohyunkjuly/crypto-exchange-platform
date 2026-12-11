package com.exchange.spot.order;

import com.exchange.spot.symbol.SpotSymbol;
import java.util.UUID;

/** Unwired, sub-account orders go unchecked (docs/reference/copy-trading.md). */
public interface SubAccountOrderHook {

    void beforeLock(UUID orderId, Long userId, SpotSymbol market, Side side, long lockAmount, long quantity);
}
