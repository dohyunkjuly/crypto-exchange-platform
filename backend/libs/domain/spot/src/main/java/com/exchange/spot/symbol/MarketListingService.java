package com.exchange.spot.symbol;

import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetRepository;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The audit row is the caller's to write, in the same transaction (docs/reference/admin.md). */
@Service
public class MarketListingService {

    public static final Set<SymbolStatus> SETTABLE = Set.of(SymbolStatus.TRADING, SymbolStatus.CANCEL_ONLY);

    public record NewMarket(Long baseAssetId, Long quoteAssetId, int commandPartition,
                            long priceTick, long qtyStep, Limits limits) {
    }

    public record Limits(long minQty, long maxQty, long minNotional, Long maxNotional,
                         Long marketMinQty, Long marketMaxQty, Long minQuoteQty, Long maxQuoteQty,
                         Integer priceBandBps, int maxOpenOrders, int maxOpenConditionalOrders,
                         boolean marketOrdersEnabled, boolean stopOrdersEnabled) {
    }

    private final SpotSymbolRepository markets;
    private final AssetRepository assets;

    public MarketListingService(SpotSymbolRepository markets, AssetRepository assets) {
        this.markets = markets;
        this.assets = assets;
    }

    @Transactional
    public SpotSymbol list(NewMarket request, int partitionCount) {
        Asset base = asset(request.baseAssetId());
        Asset quote = asset(request.quoteAssetId());
        if (base.getId().equals(quote.getId())) {
            throw new IllegalArgumentException("a market needs two different assets");
        }
        if (request.commandPartition() < 0 || request.commandPartition() >= partitionCount) {
            throw new IllegalArgumentException("the engine has partitions 0 to " + (partitionCount - 1));
        }
        String symbol = base.getSymbol() + quote.getSymbol();
        if (symbol.length() > 20) {
            throw new IllegalArgumentException("the market's name would be longer than 20 characters");
        }
        if (markets.findByBaseAssetIdAndQuoteAssetId(base.getId(), quote.getId()).isPresent()
                || markets.findBySymbol(symbol).isPresent()) {
            throw new IllegalStateException(symbol + " is already listed");
        }
        positive(request.priceTick(), "the price tick");
        positive(request.qtyStep(), "the quantity step");
        check(request.limits(), request.qtyStep());

        SpotSymbol market = new SpotSymbol(symbol, base.getId(), quote.getId(), request.priceTick(),
                request.qtyStep(), request.limits().minQty(), request.limits().maxQty(),
                request.limits().minNotional(), request.commandPartition());
        apply(market, request.limits());
        return markets.save(market);
    }

    @Transactional
    public SpotSymbol setStatus(Long marketId, SymbolStatus target) {
        SpotSymbol market = market(marketId);
        if (!SETTABLE.contains(target)) {
            throw new IllegalArgumentException("staff set a market to TRADING or CANCEL_ONLY only");
        }
        SymbolStatus from = market.getStatus();
        if (from == target) {
            throw new IllegalStateException("already " + target);
        }
        if (from == SymbolStatus.PRE_TRADING && target != SymbolStatus.TRADING) {
            throw new IllegalArgumentException("a new market can only be opened");
        }
        if (from == SymbolStatus.POST_TRADING || from == SymbolStatus.DELISTED) {
            throw new IllegalArgumentException("a " + from + " market is not run from here");
        }
        market.setStatus(target);
        return markets.save(market);
    }

    @Transactional
    public SpotSymbol setLimits(Long marketId, Limits limits) {
        SpotSymbol market = market(marketId);
        check(limits, market.getQtyStep());
        apply(market, limits);
        return markets.save(market);
    }

    public SpotSymbol market(Long marketId) {
        return markets.findById(marketId).orElseThrow(() -> new MarketNotFound(marketId));
    }

    public static final class MarketNotFound extends IllegalArgumentException {
        MarketNotFound(Long id) {
            super("no market " + id);
        }
    }

    private Asset asset(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("both assets are required");
        }
        return assets.findById(id).orElseThrow(() -> new IllegalArgumentException("no asset " + id));
    }

    private static void check(Limits l, long qtyStep) {
        positive(l.minQty(), "the minimum quantity");
        onStep(l.minQty(), qtyStep, "the minimum quantity");
        onStep(l.maxQty(), qtyStep, "the maximum quantity");
        if (l.maxQty() < l.minQty()) {
            throw new IllegalArgumentException("the maximum quantity is below the minimum");
        }
        positive(l.minNotional(), "the minimum order value");
        if (l.maxNotional() != null && l.maxNotional() < l.minNotional()) {
            throw new IllegalArgumentException("the maximum order value is below the minimum");
        }
        pair(l.marketMinQty(), l.marketMaxQty(), "market-order quantity");
        if (l.marketMinQty() != null) {
            onStep(l.marketMinQty(), qtyStep, "the minimum market-order quantity");
        }
        if (l.marketMaxQty() != null) {
            onStep(l.marketMaxQty(), qtyStep, "the maximum market-order quantity");
        }
        pair(l.minQuoteQty(), l.maxQuoteQty(), "market-buy spend");
        if (l.priceBandBps() != null && (l.priceBandBps() < 1 || l.priceBandBps() > 10_000)) {
            throw new IllegalArgumentException("the price band is 1 to 10000 bps");
        }
        if (l.maxOpenOrders() < 1 || l.maxOpenConditionalOrders() < 0) {
            throw new IllegalArgumentException("a market allows at least one open order");
        }
    }

    private static void pair(Long min, Long max, String what) {
        if (min != null) {
            positive(min, "the minimum " + what);
        }
        if (max != null) {
            positive(max, "the maximum " + what);
        }
        if (min != null && max != null && max < min) {
            throw new IllegalArgumentException("the maximum " + what + " is below the minimum");
        }
    }

    private static void positive(long value, String what) {
        if (value <= 0) {
            throw new IllegalArgumentException(what + " must be above zero");
        }
    }

    private static void onStep(long value, long step, String what) {
        if (value % step != 0) {
            throw new IllegalArgumentException(what + " is not a multiple of the quantity step");
        }
    }

    private static void apply(SpotSymbol m, Limits l) {
        m.setMinQty(l.minQty());
        m.setMaxQty(l.maxQty());
        m.setMinNotional(l.minNotional());
        m.setMaxNotional(l.maxNotional());
        m.setMarketMinQty(l.marketMinQty());
        m.setMarketMaxQty(l.marketMaxQty());
        m.setMinQuoteQty(l.minQuoteQty());
        m.setMaxQuoteQty(l.maxQuoteQty());
        m.setPriceBandBps(l.priceBandBps());
        m.setMaxOpenOrders(l.maxOpenOrders());
        m.setMaxOpenConditionalOrders(l.maxOpenConditionalOrders());
        m.setMarketOrdersEnabled(l.marketOrdersEnabled());
        m.setStopOrdersEnabled(l.stopOrdersEnabled());
    }
}
