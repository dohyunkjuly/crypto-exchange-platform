package com.exchange.marketdata.depth;

import java.util.ArrayList;
import java.util.List;

public final class PriceGrouping {

    private static final int DERIVED_DECADES = 4;

    private PriceGrouping() {
    }

    public static long bucketOf(long price, long grouping, BookSide side) {
        if (grouping <= 0) {
            throw new IllegalArgumentException("grouping must be positive, was " + grouping);
        }
        long remainder = Math.floorMod(price, grouping);
        if (remainder == 0) {
            return price;
        }
        return side == BookSide.BID
                ? price - remainder
                : price - remainder + grouping;
    }

    public static List<Long> derivedFrom(long priceTick) {
        if (priceTick <= 0) {
            throw new IllegalArgumentException("priceTick must be positive, was " + priceTick);
        }
        List<Long> groupings = new ArrayList<>(DERIVED_DECADES);
        long grouping = priceTick;
        for (int decade = 0; decade < DERIVED_DECADES; decade++) {
            groupings.add(grouping);
            grouping *= 10;
        }
        return List.copyOf(groupings);
    }

    public static boolean areValidFor(List<Long> groupings, long priceTick) {
        if (groupings.isEmpty()) {
            return false;
        }
        long previous = 0;
        for (Long grouping : groupings) {
            if (grouping == null || grouping < priceTick || grouping % priceTick != 0) {
                return false;
            }
            if (grouping <= previous) {
                return false;
            }
            previous = grouping;
        }
        return true;
    }
}
