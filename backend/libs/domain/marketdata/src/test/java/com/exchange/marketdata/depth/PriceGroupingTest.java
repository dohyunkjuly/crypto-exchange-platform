package com.exchange.marketdata.depth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class PriceGroupingTest {

    private static final long ONE = 100_000_000L;
    private static final long CENT = ONE / 100;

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

    @Test
    void groupingAtTheTickChangesNothing() {
        assertThat(PriceGrouping.bucketOf(60_000_37000000L, CENT, BookSide.BID))
                .isEqualTo(60_000_37000000L);
        assertThat(PriceGrouping.bucketOf(60_000_37000000L, CENT, BookSide.ASK))
                .isEqualTo(60_000_37000000L);
    }

    @Test
    void worksAtTheScaleOfACheapAsset() {
        long tenthOfACent = ONE / 1000;
        assertThat(PriceGrouping.bucketOf(15_000_000L, tenthOfACent, BookSide.BID))
                .isEqualTo(15_000_000L);
        assertThat(PriceGrouping.bucketOf(15_050_000L, tenthOfACent, BookSide.BID))
                .isEqualTo(15_000_000L);
        assertThat(PriceGrouping.bucketOf(15_050_000L, tenthOfACent, BookSide.ASK))
                .isEqualTo(15_100_000L);
    }

    @Test
    void aNonPositiveGroupingIsTheCallersMistake() {
        assertThatThrownBy(() -> PriceGrouping.bucketOf(ONE, 0, BookSide.BID))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PriceGrouping.bucketOf(ONE, -1, BookSide.BID))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void derivedGroupingsStartAtTheTickAndClimbByDecades() {
        assertThat(PriceGrouping.derivedFrom(CENT))
                .containsExactly(CENT, 10 * CENT, 100 * CENT, 1000 * CENT);
    }

    @Test
    void rejectsGroupingsThatAreNotWholeMultiplesOfTheTick() {
        assertThat(PriceGrouping.areValidFor(List.of(CENT, 10 * CENT), CENT)).isTrue();
        assertThat(PriceGrouping.areValidFor(List.of(CENT / 2), CENT)).isFalse();
        assertThat(PriceGrouping.areValidFor(List.of(CENT + 1), CENT)).isFalse();
        assertThat(PriceGrouping.areValidFor(List.of(), CENT)).isFalse();
    }

    @Test
    void rejectsGroupingsThatAreNotAscending() {
        assertThat(PriceGrouping.areValidFor(List.of(10 * CENT, CENT), CENT)).isFalse();
        assertThat(PriceGrouping.areValidFor(List.of(CENT, CENT), CENT)).isFalse();
    }
}
