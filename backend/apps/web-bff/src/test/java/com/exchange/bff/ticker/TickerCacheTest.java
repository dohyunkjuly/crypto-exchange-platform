package com.exchange.bff.ticker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.exchange.spot.symbol.MarketSymbol;
import com.exchange.spot.symbol.SymbolCatalog;
import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.ticker.Ticker;
import com.exchange.marketdata.ticker.TickerService;
import com.exchange.spot.symbol.SymbolStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TickerCacheTest {

    private static final long ONE = 100_000_000L;

    @Mock
    private SymbolCatalog catalog;

    @Mock
    private TickerService tickers;

    private TickerCache cache() {
        return new TickerCache(catalog, tickers);
    }

    @Test
    void aFailedRefreshKeepsServingThePreviousSnapshot() {
        when(catalog.visible()).thenReturn(List.of(market("AAAUSDT")));
        stub("AAAUSDT", 5 * ONE);

        TickerCache cache = cache();
        cache.refresh();
        List<Ticker> good = cache.all();

        when(catalog.visible()).thenThrow(new IllegalStateException("mongo is down"));
        cache.refresh();

        assertThat(cache.all()).isSameAs(good);
    }

    private void stub(String symbol, long quoteVolume) {
        when(tickers.of(Market.SPOT, symbol)).thenReturn(Optional.of(new Ticker(
                symbol, 100 * ONE, 110 * ONE, 90 * ONE, 105 * ONE, 5 * ONE, 500,
                quoteVolume / 100, quoteVolume, 7,
                Instant.EPOCH, Instant.EPOCH.plusSeconds(86_400))));
    }

    private static MarketSymbol market(String symbol) {
        return new MarketSymbol(symbol, symbol.substring(0, 3), "USDT", SymbolStatus.TRADING,
                ONE / 100, ONE / 100_000, ONE / 1000, 9000 * ONE, 10 * ONE, null, null, null, null, null, 8, 8, true, true,
                List.of(ONE / 100, ONE / 10), 0);
    }
}
