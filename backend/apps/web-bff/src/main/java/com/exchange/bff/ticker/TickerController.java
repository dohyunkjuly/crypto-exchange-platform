package com.exchange.bff.ticker;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.bff.ticker.dto.TickerView;
import com.exchange.core.api.exception.ApiException;
import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.ticker.TickerService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/market")
public class TickerController {

    private final TickerService tickers;
    private final TickerCache allTickers;

    public TickerController(TickerService tickers, TickerCache allTickers) {
        this.tickers = tickers;
        this.allTickers = allTickers;
    }

    @GetMapping("/tickers")
    public List<TickerView> tickers() {
        return allTickers.all().stream().map(TickerView::of).toList();
    }

    @GetMapping("/{symbol}/ticker")
    public TickerView ticker(@PathVariable String symbol) {
        return tickers.of(Market.SPOT, symbol)
                .map(TickerView::of)
                .orElseThrow(() -> new ApiException(BffHttpErrorCode.NO_MARKET_DATA));
    }
}
