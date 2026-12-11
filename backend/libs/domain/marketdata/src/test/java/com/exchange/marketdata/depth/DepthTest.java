package com.exchange.marketdata.depth;

import static com.exchange.marketdata.depth.DepthBookFixture.levels;
import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.marketdata.candle.Market;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DepthTest {

    private static final String SYMBOL = "BTCUSDT";
    private static final long ONE = 100_000_000L;

    private static String price(long whole) {
        return String.valueOf(whole * ONE);
    }

    private static long scaled(long whole) {
        return whole * ONE;
    }

    private static String at(long scaledPrice) {
        return String.valueOf(scaledPrice);
    }

    @Test
    void fullOrdersByNumericPriceNotByKeyText() {
        Map<String, Long> bids = levels(price(9), ONE, price(100), 2 * ONE, price(90), 3 * ONE);
        Map<String, Long> asks = levels(price(900), ONE, price(1000), 2 * ONE, price(90), 3 * ONE);

        Depth depth = Depth.ofFull(DepthBookFixture.full(Market.SPOT, SYMBOL, 1, bids, asks), 10);

        assertThat(depth.bids()).extracting(DepthLevel::price)
                .containsExactly(scaled(100), scaled(90), scaled(9));
        assertThat(depth.asks()).extracting(DepthLevel::price)
                .containsExactly(scaled(90), scaled(900), scaled(1000));
    }

    @Test
    void fullAppliesTheLimitToTheBestLevelsNotTheFirstEncountered() {
        Map<String, Long> bids = levels(price(99), ONE, price(101), 2 * ONE, price(100), 3 * ONE);
        Map<String, Long> asks = levels(price(105), ONE, price(103), 2 * ONE);

        Depth depth = Depth.ofFull(DepthBookFixture.full(Market.SPOT, SYMBOL, 1, bids, asks), 1);

        assertThat(depth.bids()).containsExactly(new DepthLevel(scaled(101), 2 * ONE));
        assertThat(depth.asks()).containsExactly(new DepthLevel(scaled(103), 2 * ONE));
    }

    @Test
    void fullDropsLevelsWithNothingRestingOnThem() {
        Map<String, Long> bids = levels(price(101), 0L, price(100), 2 * ONE, price(99), -ONE);

        Depth depth = Depth.ofFull(
                DepthBookFixture.full(Market.SPOT, SYMBOL, 1, bids, Map.of()), 10);

        assertThat(depth.bids()).containsExactly(new DepthLevel(scaled(100), 2 * ONE));
        assertThat(depth.asks()).isEmpty();
    }

    @Test
    void groupingSumsEveryLevelThatFallsInABucket() {
        Map<String, Long> bids = levels(
                at(scaled(101) + 70_000_000L), ONE,
                at(scaled(101) + 20_000_000L), 2 * ONE,
                price(100), 3 * ONE);
        Map<String, Long> asks = levels(
                at(scaled(103) + 10_000_000L), ONE,
                at(scaled(103) + 90_000_000L), 2 * ONE,
                price(105), 3 * ONE);

        Depth depth = Depth.grouped(
                DepthBookFixture.full(Market.SPOT, SYMBOL, 5, bids, asks), scaled(1), 10);

        assertThat(depth.bids()).containsExactly(
                new DepthLevel(scaled(101), 3 * ONE),
                new DepthLevel(scaled(100), 3 * ONE));
        assertThat(depth.asks()).containsExactly(
                new DepthLevel(scaled(104), 3 * ONE),
                new DepthLevel(scaled(105), 3 * ONE));
    }

    @Test
    void theLimitCountsBucketsRatherThanUnderlyingLevels() {
        Map<String, Long> bids = levels(
                at(scaled(101) + 70_000_000L), ONE,
                at(scaled(101) + 20_000_000L), ONE,
                at(scaled(100) + 50_000_000L), ONE,
                price(99), ONE);

        Depth depth = Depth.grouped(
                DepthBookFixture.full(Market.SPOT, SYMBOL, 5, bids, Map.of()), scaled(1), 2);

        assertThat(depth.bids()).containsExactly(
                new DepthLevel(scaled(101), 2 * ONE),
                new DepthLevel(scaled(100), ONE));
    }

    @Test
    void missingSidesReadAsEmptyRatherThanFailing() {
        DepthBook noArrays = DepthBookFixture.top(Market.SPOT, SYMBOL, 3, null, null);
        DepthBook noLadder = DepthBookFixture.full(Market.SPOT, SYMBOL, 3, null, null);

        assertThat(Depth.ofTop(noArrays, 20).bids()).isEmpty();
        assertThat(Depth.ofTop(noArrays, 20).asks()).isEmpty();
        assertThat(Depth.ofFull(noLadder, 20).bids()).isEmpty();
        assertThat(Depth.ofFull(noLadder, 20).asks()).isEmpty();
    }
}
