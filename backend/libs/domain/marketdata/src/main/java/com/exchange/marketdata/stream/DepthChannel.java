package com.exchange.marketdata.stream;

import com.exchange.common.money.Money;
import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.Depth;
import com.exchange.marketdata.depth.DepthBook;
import com.exchange.marketdata.depth.DepthGroupings;
import com.exchange.marketdata.depth.DepthService;
import com.exchange.marketdata.stream.exception.StreamExceptions.InvalidGroupingException;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class DepthChannel implements WsChannel {

    public static final String NAME = "depth";

    private static final int LEVELS = DepthBook.TOP_LEVELS;

    private final DepthService depth;
    private final DepthGroupings catalog;

    public DepthChannel(DepthService depth, DepthGroupings catalog) {
        this.depth = depth;
        this.catalog = catalog;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public void validate(Subscription subscription) {
        if (subscription.grouping().isEmpty()) {
            return;
        }
        long grouping = parse(subscription.grouping());
        catalog.groupingsOf(subscription.symbol()).ifPresent(offered -> {
            if (!offered.contains(grouping)) {
                throw new InvalidGroupingException("Unsupported grouping for " + subscription.symbol() + ": "
                        + subscription.grouping());
            }
        });
    }

    static long parse(String grouping) {
        try {
            long scaled = Money.toWire(grouping);
            if (scaled <= 0) {
                throw new IllegalArgumentException("grouping must be positive");
            }
            return scaled;
        } catch (ArithmeticException | IllegalArgumentException e) {
            throw new InvalidGroupingException("Unreadable grouping: " + grouping);
        }
    }

    @Override
    public Optional<WsMessage<?>> initialFrame(Subscription subscription) {
        return Optional.of(current(subscription)
                .map(DepthChannel::frameOf)
                .orElseGet(() -> WsMessage.push(NAME, DepthData.empty(subscription.symbol()))));
    }

    static WsMessage<DepthData> frameOf(Depth book) {
        return WsMessage.push(NAME, DepthData.of(book));
    }

    Optional<Depth> current(Subscription subscription) {
        return subscription.grouping().isEmpty()
                ? depth.of(Market.SPOT, subscription.symbol(), LEVELS)
                : depth.grouped(Market.SPOT, subscription.symbol(),
                        parse(subscription.grouping()), LEVELS);
    }

    Optional<DepthService.Views> currentViews(java.util.Collection<Long> groupings,
                                              boolean includeUngrouped, String symbol) {
        return depth.views(Market.SPOT, symbol, groupings, includeUngrouped, LEVELS);
    }
}
