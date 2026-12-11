package com.exchange.marketdata.depth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PriceGroupingTest {

    private static final long ONE = 100_000_000L;

    @Test
    void aBidRoundsDownAwayFromTheSpread() {
        assertThat(PriceGrouping.bucketOf(60_000_70000000L, ONE, BookSide.BID))
                .isEqualTo(60_000_00000000L);
        assertThat(PriceGrouping.bucketOf(60_000_99999999L, ONE, BookSide.BID))
                .isEqualTo(60_000_00000000L);
    }

    @Test
    void anAskRoundsUpAwayFromTheSpread() {
        assertThat(PriceGrouping.bucketOf(60_001_30000000L, ONE, BookSide.ASK))
                .isEqualTo(60_002_00000000L);
        assertThat(PriceGrouping.bucketOf(60_001_00000001L, ONE, BookSide.ASK))
                .isEqualTo(60_002_00000000L);
    }

    @Test
    void aPriceOnABoundaryDoesNotMove() {
        assertThat(PriceGrouping.bucketOf(60_000_00000000L, ONE, BookSide.BID))
                .isEqualTo(60_000_00000000L);
        assertThat(PriceGrouping.bucketOf(60_000_00000000L, ONE, BookSide.ASK))
                .isEqualTo(60_000_00000000L);
    }
}
