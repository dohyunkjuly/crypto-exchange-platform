package com.exchange.spot.symbol;

import com.exchange.marketdata.depth.DepthGroupings;
import com.exchange.marketdata.depth.PriceGrouping;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SymbolCatalog implements DepthGroupings {

    private static final Logger log = LoggerFactory.getLogger(SymbolCatalog.class);

    private static final Set<SymbolStatus> VISIBLE = EnumSet.of(
            SymbolStatus.TRADING, SymbolStatus.HALTED,
            SymbolStatus.CANCEL_ONLY, SymbolStatus.POST_TRADING);

    private final SpotSymbolRepository symbols;
    private final AssetRepository assets;

    private volatile Map<String, MarketSymbol> snapshot = Map.of();

    public SymbolCatalog(SpotSymbolRepository symbols, AssetRepository assets) {
        this.symbols = symbols;
        this.assets = assets;
        refresh();
    }

    public List<MarketSymbol> visible() {
        return List.copyOf(snapshot.values());
    }

    public Optional<MarketSymbol> find(String symbol) {
        return Optional.ofNullable(snapshot.get(symbol));
    }

    @Override
    public Optional<List<Long>> groupingsOf(String symbol) {
        return find(symbol).map(MarketSymbol::depthGroupings);
    }

    @Scheduled(fixedDelayString = "${exchange.reference.refresh-ms:60000}")
    public final void refresh() {
        try {
            snapshot = build();
        } catch (RuntimeException e) {
            log.warn("could not refresh the symbol catalog; serving the previous one", e);
        }
    }

    private Map<String, MarketSymbol> build() {
        Map<Long, Asset> byId = assets.findAll().stream()
                .collect(Collectors.toMap(Asset::getId, Function.identity()));

        Map<String, MarketSymbol> built = new LinkedHashMap<>();
        symbols.findAll().stream()
                .filter(symbol -> VISIBLE.contains(symbol.getStatus()))
                .sorted(Comparator.comparing(SpotSymbol::getSymbol))
                .forEach(symbol -> {
                    Asset base = byId.get(symbol.getBaseAssetId());
                    Asset quote = byId.get(symbol.getQuoteAssetId());
                    if (base != null && quote != null) {
                        built.put(symbol.getSymbol(), toMarket(symbol, base, quote));
                    }
                });
        return Map.copyOf(built);
    }

    private static MarketSymbol toMarket(SpotSymbol symbol, Asset base, Asset quote) {
        return new MarketSymbol(symbol.getSymbol(), base.getSymbol(), quote.getSymbol(),
                symbol.getStatus(), symbol.getPriceTick(), symbol.getQtyStep(),
                symbol.getMinQty(), symbol.getMaxQty(), symbol.getMinNotional(),
                symbol.getMarketMinQty(), symbol.getMarketMaxQty(), symbol.getMaxNotional(),
                symbol.getMinQuoteQty(), symbol.getMaxQuoteQty(),
                base.getDisplayDecimals(), quote.getDisplayDecimals(),
                symbol.isMarketOrdersEnabled(), symbol.isStopOrdersEnabled(),
                groupingsOf(symbol), symbol.getCommandPartition());
    }

    private static List<Long> groupingsOf(SpotSymbol symbol) {
        String configured = symbol.getDepthGroupings();
        if (configured == null || configured.isBlank()) {
            return PriceGrouping.derivedFrom(symbol.getPriceTick());
        }
        List<Long> parsed = new ArrayList<>();
        try {
            for (String value : configured.split(",")) {
                parsed.add(Long.parseLong(value.trim()));
            }
        } catch (NumberFormatException e) {
            log.warn("{} has unparseable depth_groupings '{}'; deriving from the tick",
                    symbol.getSymbol(), configured);
            return PriceGrouping.derivedFrom(symbol.getPriceTick());
        }
        if (!PriceGrouping.areValidFor(parsed, symbol.getPriceTick())) {
            log.warn("{} has depth_groupings '{}' that are not ascending whole multiples of "
                    + "its {} tick; deriving from the tick",
                    symbol.getSymbol(), configured, symbol.getPriceTick());
            return PriceGrouping.derivedFrom(symbol.getPriceTick());
        }
        return List.copyOf(parsed);
    }
}
