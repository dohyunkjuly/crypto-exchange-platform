package com.exchange.spot.symbol;

import java.util.List;

public record MarketSymbol(String symbol,
                           String baseAsset,
                           String quoteAsset,
                           SymbolStatus status,
                           long priceTick,
                           long qtyStep,
                           long minQty,
                           long maxQty,
                           long minNotional,
                           Long marketMinQty,
                           Long marketMaxQty,
                           Long maxNotional,
                           Long minQuoteQty,
                           Long maxQuoteQty,
                           int baseDecimals,
                           int quoteDecimals,
                           boolean marketOrdersEnabled,
                           boolean stopOrdersEnabled,
                           List<Long> depthGroupings,
                           int commandPartition) {
}
