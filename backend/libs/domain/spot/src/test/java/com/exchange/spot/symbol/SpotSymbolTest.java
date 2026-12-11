package com.exchange.spot.symbol;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SpotSymbolTest {

    private static final long ONE = 100_000_000L;

    private static SpotSymbol btcusdt() {
        return new SpotSymbol("BTCUSDT", 1L, 2L,
                1_000_000L, 1_000L, 10_000L, 9_000 * ONE, 10 * ONE, 0);
    }

    @Test
    void a_price_off_the_tick_is_rejected() {
        SpotSymbol s = btcusdt();
        assertTrue(s.isPriceOnTick(6_325_000_000_000L));
        assertFalse(s.isPriceOnTick(6_325_000_000_001L));
    }

    @Test
    void notional_uses_overflow_safe_arithmetic() {
        SpotSymbol s = btcusdt();
        assertTrue(s.meetsNotional(63_250 * ONE, 150_000_000L));
        assertFalse(s.meetsNotional(63_250 * ONE, 10_000L));
    }

    @Test
    @DisplayName("without market bounds, a market order uses the limit-order rule")
    void market_falls_back_to_limit_bounds() {
        SpotSymbol s = btcusdt();
        assertTrue(s.isValidQuantity(true, ONE));
        assertFalse(s.isValidQuantity(true, 10_000 * ONE));
    }

    @Test
    @DisplayName("market bounds are tighter, because a market order sweeps the book")
    void market_bounds_override_when_set() {
        SpotSymbol s = btcusdt();
        s.setMarketMaxQty(10 * ONE);

        assertTrue(s.isValidQuantity(false, 100 * ONE));
        assertFalse(s.isValidQuantity(true, 100 * ONE));
        assertTrue(s.isValidQuantity(true, 5 * ONE));
    }

    @Test
    void quote_sized_orders_are_bounded_separately() {
        SpotSymbol s = btcusdt();
        assertTrue(s.isValidQuoteQuantity(100 * ONE));

        s.setMinQuoteQty(10 * ONE);
        s.setMaxQuoteQty(1_000 * ONE);
        assertFalse(s.isValidQuoteQuantity(5 * ONE));
        assertTrue(s.isValidQuoteQuantity(100 * ONE));
        assertFalse(s.isValidQuoteQuantity(5_000 * ONE));
        assertFalse(s.isValidQuoteQuantity(0));
    }
}
