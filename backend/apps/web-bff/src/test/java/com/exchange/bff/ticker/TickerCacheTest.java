package com.exchange.bff.ticker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
    void ordersMarketsByQuoteVolumeBusiestFirst() {
        when(catalog.visible()).thenReturn(List.of(
                market("AAAUSDT"), market("BBBUSDT"), market("CCCUSDT")));
        stub("AAAUSDT", 5 * ONE);
        stub("BBBUSDT", 900 * ONE);
        stub("CCCUSDT", 40 * ONE);

        TickerCache cache = cache();
        cache.refresh();

        assertThat(cache.all()).extracting(Ticker::symbol)
                .containsExactly("BBBUSDT", "CCCUSDT", "AAAUSDT");
    }

    @Test
    void aMarketWithNoHistoryStillAppearsWithZeros() {
        when(catalog.visible()).thenReturn(List.of(market("NEWUSDT"), market("OLDUSDT")));
        when(tickers.of(Market.SPOT, "NEWUSDT")).thenReturn(Optional.empty());
        stub("OLDUSDT", 10 * ONE);

        TickerCache cache = cache();
        cache.refresh();

        assertThat(cache.all()).extracting(Ticker::symbol)
                .containsExactlyInAnyOrder("NEWUSDT", "OLDUSDT");
        assertThat(cache.all()).filteredOn(t -> t.symbol().equals("NEWUSDT"))
                .singleElement()
                .returns(0L, Ticker::quoteVolume)
                .returns(0L, Ticker::lastPrice);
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

    @Test
    void readingDoesNotRecompute() {
        when(catalog.visible()).thenReturn(List.of(market("AAAUSDT")));
        stub("AAAUSDT", 5 * ONE);

        TickerCache cache = cache();
        cache.refresh();
        cache.all();
        cache.all();

        verify(tickers).of(Market.SPOT, "AAAUSDT");
    }

    @Test
    void beforeTheFirstRefreshTheListIsEmptyRatherThanNull() {
        TickerCache cache = cache();

        assertThat(cache.all()).isEmpty();
        verify(catalog, never()).visible();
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
