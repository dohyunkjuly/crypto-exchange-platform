package com.exchange.bff.trade;

import com.exchange.bff.common.security.TradingAccount;
import com.exchange.bff.trade.dto.MyTradeView;
import com.exchange.spot.trade.TradeQueryService;
import com.exchange.user.identity.User;
import com.exchange.spot.history.TimeRange;
import com.exchange.spot.trade.dto.UserTrade;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/trades")
public class TradeController {

    private static final int DEFAULT_PAGE_SIZE = 50;

    private final TradeQueryService trades;

    public TradeController(TradeQueryService trades) {
        this.trades = trades;
    }

    @GetMapping
    public List<MyTradeView> myTrades(@TradingAccount User user,
                                      @RequestParam(required = false) String symbol,
                                      @RequestParam(required = false) UserTrade.Side side,
                                      @RequestParam(required = false) Instant from,
                                      @RequestParam(required = false) Instant to,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE)
                                      int size) {
        TimeRange range = TimeRange.of(from, to, Instant.now());
        return trades.history(user.getId(), symbol, side, range, page, clamp(size)).stream()
                .map(MyTradeView::of)
                .toList();
    }

    private static int clamp(int size) {
        return size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, TradeQueryService.MAX_PAGE_SIZE);
    }
}
