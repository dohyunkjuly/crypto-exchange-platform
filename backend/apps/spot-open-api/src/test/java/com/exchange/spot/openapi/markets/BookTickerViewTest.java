package com.exchange.spot.openapi.markets;

import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.marketdata.depth.Depth;
import com.exchange.marketdata.depth.DepthLevel;
import com.exchange.spot.openapi.markets.dto.BookTickerView;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BookTickerViewTest {

    private static final long ONE = 100_000_000L;

    @Test
    @DisplayName("the first level of each side, as decimal strings")
    void bestOfEachSide() {
        Depth depth = new Depth("BTCUSDT",
                List.of(new DepthLevel(101 * ONE, 2 * ONE), new DepthLevel(100 * ONE, 9 * ONE)),
                List.of(new DepthLevel(103 * ONE + ONE / 2, ONE / 4), new DepthLevel(104 * ONE, 9 * ONE)), 42L);

        assertThat(BookTickerView.of(depth))
                .isEqualTo(new BookTickerView("BTCUSDT", 42L, "101", "2", "103.5", "0.25"));
    }

    @Test
    @DisplayName("a side with no orders is null, not zero")
    void anEmptySideIsNull() {
        Depth bidsOnly = new Depth("BTCUSDT", List.of(new DepthLevel(101 * ONE, 2 * ONE)), List.of(), 7L);

        assertThat(BookTickerView.of(bidsOnly)).isEqualTo(new BookTickerView("BTCUSDT", 7L, "101", "2", null, null));
        assertThat(BookTickerView.empty("BTCUSDT")).isEqualTo(new BookTickerView("BTCUSDT", 0L, null, null, null, null));
    }
}
