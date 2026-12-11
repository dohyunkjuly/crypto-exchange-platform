package com.exchange.bff.symbol.dto;

import com.exchange.spot.symbol.MarketSymbol;
import com.exchange.common.money.Money;
import com.exchange.spot.symbol.SymbolStatus;
import java.util.List;

public record SymbolView(String symbol,
                         String baseAsset,
                         String quoteAsset,
                         SymbolStatus status,
                         String priceTick,
                         String qtyStep,
                         String minQty,
                         String maxQty,
                         String minNotional,
                         String marketMinQty,
                         String marketMaxQty,
                         String maxNotional,
                         String minQuoteQty,
                         String maxQuoteQty,
                         int baseDecimals,
                         int quoteDecimals,
                         boolean marketOrdersEnabled,
                         boolean stopOrdersEnabled,
                         List<String> depthGroupings,
                         boolean paused) {

    public static SymbolView of(MarketSymbol market, boolean paused) {
        return new SymbolView(market.symbol(),
                market.baseAsset(),
                market.quoteAsset(),
                market.status(),
                Money.toDecimal(market.priceTick()),
                Money.toDecimal(market.qtyStep()),
                Money.toDecimal(market.minQty()),
                Money.toDecimal(market.maxQty()),
                Money.toDecimal(market.minNotional()),
                optional(market.marketMinQty()), optional(market.marketMaxQty()), optional(market.maxNotional()),
                optional(market.minQuoteQty()), optional(market.maxQuoteQty()),
                market.baseDecimals(),
                market.quoteDecimals(),
                market.marketOrdersEnabled(),
                market.stopOrdersEnabled(),
                market.depthGroupings().stream().map(Money::toDecimal).toList(),
                paused);
    }

    /** A bound that is not configured is null on the wire, never "0": zero would read as "nothing allowed". */
    private static String optional(Long scaled) {
        return scaled == null ? null : Money.toDecimal(scaled);
    }
}
