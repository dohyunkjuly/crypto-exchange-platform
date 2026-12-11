package com.exchange.bff.fee.dto;

import com.exchange.fee.FeeQueryService.UserFeeSummary;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.math.RoundingMode;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FeeRatesView(int makerBps,
                           int takerBps,
                           String makerPercent,
                           String takerPercent,
                           Integer tierLevel,
                           String tierName,
                           boolean custom) {

    private static final BigDecimal BPS_PER_PERCENT = BigDecimal.valueOf(100);

    public static FeeRatesView of(UserFeeSummary summary) {
        return new FeeRatesView(summary.rates().makerBps(),
                summary.rates().takerBps(),
                percent(summary.rates().makerBps()),
                percent(summary.rates().takerBps()),
                summary.tierLevel(),
                summary.tierName(),
                summary.custom());
    }

    /** Four decimal places: 1 bps is 0.0100%, and fewer would silently lose a half-basis-point tier. */
    private static String percent(int bps) {
        return BigDecimal.valueOf(bps)
                .divide(BPS_PER_PERCENT, 4, RoundingMode.UNNECESSARY)
                .toPlainString();
    }
}
