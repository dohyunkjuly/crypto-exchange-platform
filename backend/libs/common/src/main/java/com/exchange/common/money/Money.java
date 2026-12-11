package com.exchange.common.money;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** Money never touches a {@code double}: anything that would lose precision throws (docs/reference/money.md). */
public final class Money {

    /** Wire values are scaled by 1e8, matching proto/exchange/spot/v1/common.proto. */
    public static final int SCALE = 8;

    public static final long SCALE_FACTOR = 100_000_000L;

    private static final BigDecimal MULTIPLIER = BigDecimal.TEN.pow(SCALE);

    private static final BigInteger BIG_SCALE_FACTOR = BigInteger.valueOf(SCALE_FACTOR);

    private Money() {
    }

    /**
     * Scaled multiply: {@code a * b / 1e8}. Never write {@code price * quantity / 100_000_000L} by hand:
     * the product needs 128 bits and wraps silently to a negative for any trade above ~0.015 BTC.
     */
    public static long multiply(long a, long b) {
        if (a % SCALE_FACTOR == 0) {
            return Math.multiplyExact(a / SCALE_FACTOR, b);
        }
        if (b % SCALE_FACTOR == 0) {
            return Math.multiplyExact(a, b / SCALE_FACTOR);
        }
        // Room for the product only if the two magnitudes together fit in 63 bits.
        if (Long.numberOfLeadingZeros(Math.abs(a)) + Long.numberOfLeadingZeros(Math.abs(b)) > 64) {
            return a * b / SCALE_FACTOR;
        }
        return BigInteger.valueOf(a)
                .multiply(BigInteger.valueOf(b))
                .divide(BIG_SCALE_FACTOR)
                .longValueExact();
    }

    public static long divide(long a, long b) {
        if (b == 0) {
            throw new ArithmeticException("division by zero");
        }
        if (Long.numberOfLeadingZeros(Math.abs(a)) > 27) {
            return a * SCALE_FACTOR / b;
        }
        return BigInteger.valueOf(a)
                .multiply(BIG_SCALE_FACTOR)
                .divide(BigInteger.valueOf(b))
                .longValueExact();
    }

    /** Signed, for maker rebates. Truncates toward zero, so a fee never rounds up against the user. */
    public static long applyBps(long amount, int bps) {
        if (Long.numberOfLeadingZeros(Math.abs(amount)) > 18) {
            return amount * bps / 10_000L;
        }
        return BigInteger.valueOf(amount)
                .multiply(BigInteger.valueOf(bps))
                .divide(BigInteger.valueOf(10_000L))
                .longValueExact();
    }

    public static long toWire(String decimal) {
        BigDecimal parsed = new BigDecimal(decimal);
        if (parsed.stripTrailingZeros().scale() > SCALE) {
            throw new IllegalArgumentException(
                    "value " + decimal + " has more than " + SCALE + " decimal places");
        }
        return parsed.multiply(MULTIPLIER).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
    }

    public static String toDecimal(long wire) {
        return BigDecimal.valueOf(wire).divide(MULTIPLIER).toPlainString();
    }
}
