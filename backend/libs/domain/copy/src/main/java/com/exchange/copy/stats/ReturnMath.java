package com.exchange.copy.stats;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

public final class ReturnMath {

    public record Point(long equity, long netTransfers) {
    }

    private static final BigDecimal BPS = BigDecimal.valueOf(10_000);
    private static final BigDecimal LIMIT = BigDecimal.valueOf(1_000_000_000);

    private ReturnMath() {
    }

    public static List<BigDecimal> growth(List<Point> points) {
        List<BigDecimal> out = new ArrayList<>(points.size());
        BigDecimal growth = BigDecimal.ONE;
        for (int i = 0; i < points.size(); i++) {
            if (i > 0 && points.get(i - 1).equity() > 0) {
                long after = points.get(i).equity() - points.get(i).netTransfers();
                growth = growth.multiply(BigDecimal.valueOf(Math.max(after, 0))
                        .divide(BigDecimal.valueOf(points.get(i - 1).equity()), MathContext.DECIMAL64), MathContext.DECIMAL64);
            }
            out.add(growth);
        }
        return out;
    }

    public static Integer chainedBps(List<Point> points) {
        if (!measurable(points)) {
            return null;
        }
        List<BigDecimal> growth = growth(points);
        return bps(growth.get(growth.size() - 1).subtract(BigDecimal.ONE));
    }

    public static Integer maxDrawdownBps(List<Point> points) {
        if (!measurable(points)) {
            return null;
        }
        BigDecimal peak = null;
        BigDecimal worst = BigDecimal.ZERO;
        for (BigDecimal g : growth(points)) {
            peak = peak == null ? g : peak.max(g);
            if (peak.signum() > 0) {
                worst = worst.max(peak.subtract(g).divide(peak, MathContext.DECIMAL64));
            }
        }
        return bps(worst);
    }

    public static Long earned(List<Point> points) {
        if (!measurable(points)) {
            return null;
        }
        long earned = 0;
        for (int i = 1; i < points.size(); i++) {
            if (points.get(i - 1).equity() > 0) {
                earned += points.get(i).equity() - points.get(i).netTransfers() - points.get(i - 1).equity();
            }
        }
        return earned;
    }

    private static boolean measurable(List<Point> points) {
        for (int i = 1; i < points.size(); i++) {
            if (points.get(i - 1).equity() > 0) {
                return true;
            }
        }
        return false;
    }

    private static int bps(BigDecimal ratio) {
        return ratio.multiply(BPS).setScale(0, RoundingMode.HALF_EVEN).min(LIMIT).intValueExact();
    }
}
