package com.exchange.bff.market;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.bff.market.dto.CandleView;
import com.exchange.bff.market.dto.DepthView;
import com.exchange.bff.symbol.dto.SymbolView;
import com.exchange.bff.market.dto.TradeView;
import com.exchange.common.money.Money;
import com.exchange.core.api.exception.ApiException;
import com.exchange.marketdata.candle.CandleInterval;
import com.exchange.marketdata.candle.CandleService;
import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.DepthService;
import com.exchange.marketdata.tape.TradeTapeService;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/market")
public class MarketDataController {

    private static final int DEFAULT_LIMIT = 500;

    private static final int DEFAULT_DEPTH = 20;

    private static final int DEFAULT_TRADES = 50;

    private final CandleService candles;
    private final DepthService depth;
    private final TradeTapeService trades;

    public MarketDataController(CandleService candles, DepthService depth,
                                TradeTapeService trades) {
        this.candles = candles;
        this.depth = depth;
        this.trades = trades;
    }

    /** Reads the public tape: spot_trades holds who traded with whom. */
    @GetMapping("/{symbol}/trades")
    public List<TradeView> trades(@PathVariable String symbol,
                                  @RequestParam(defaultValue = "" + DEFAULT_TRADES) int limit) {
        return trades.recent(Market.SPOT, symbol, clampTrades(limit)).stream()
                .map(TradeView::of)
                .toList();
    }

    @GetMapping("/{symbol}/candles")
    public List<CandleView> candles(@PathVariable String symbol,
                                    @RequestParam(defaultValue = "1m") String interval,
                                    @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit,
                                    @RequestParam(required = false) Instant endTime) {
        return candles.latestFilled(Market.SPOT, symbol, parse(interval), clamp(limit), endTime != null ? endTime : Instant.now()).stream()
                .map(CandleView::of)
                .toList();
    }

    @GetMapping("/{symbol}/depth")
    public DepthView depth(@PathVariable String symbol,
                           @RequestParam(defaultValue = "" + DEFAULT_DEPTH) int limit,
                           @RequestParam(required = false) String grouping) {
        int levels = clampDepth(limit);
        return (grouping == null || grouping.isBlank()
                ? depth.of(Market.SPOT, symbol, levels)
                : depth.grouped(Market.SPOT, symbol, parseGrouping(grouping), levels))
                .map(DepthView::of)
                .orElseGet(() -> DepthView.empty(symbol));
    }

    private static long parseGrouping(String grouping) {
        try {
            long scaled = Money.toWire(grouping);
            if (scaled <= 0) {
                throw new IllegalArgumentException("grouping must be positive");
            }
            return scaled;
        } catch (ArithmeticException | IllegalArgumentException e) {
            throw new ApiException(BffHttpErrorCode.INVALID_DEPTH_GROUPING);
        }
    }

    private static CandleInterval parse(String interval) {
        try {
            return CandleInterval.ofCode(interval);
        } catch (IllegalArgumentException e) {
            throw new ApiException(BffHttpErrorCode.INVALID_CANDLE_INTERVAL);
        }
    }

    private static int clamp(int limit) {
        if (limit <= 0) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, CandleService.MAX_CANDLES);
    }

    private static int clampTrades(int limit) {
        return limit <= 0 ? DEFAULT_TRADES : Math.min(limit, TradeTapeService.MAX_TRADES);
    }

    private static int clampDepth(int limit) {
        return limit <= 0 ? DEFAULT_DEPTH : Math.min(limit, DepthService.MAX_LEVELS);
    }
}
