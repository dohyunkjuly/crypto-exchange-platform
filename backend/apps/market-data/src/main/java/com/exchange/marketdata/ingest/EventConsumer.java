package com.exchange.marketdata.ingest;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.contracts.spot.v1.OrderAccepted;
import com.exchange.contracts.spot.v1.OrderAmended;
import com.exchange.contracts.spot.v1.OrderCanceled;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TradeExecuted;
import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.BookSide;
import com.exchange.marketdata.ingest.CandleWriter.TradeTick;
import com.exchange.marketdata.ingest.DepthWriter.LevelDelta;
import com.exchange.marketdata.ingest.TradeTapeWriter.TapeEntry;
import com.exchange.marketdata.tape.PublicTrade;
import com.google.protobuf.InvalidProtocolBufferException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class EventConsumer {

    private static final Logger log = LoggerFactory.getLogger(EventConsumer.class);

    private static final Market MARKET = Market.SPOT;

    static final Duration RETRY_AFTER = Duration.ofMillis(500);

    private final CandleWriter candles;
    private final DepthWriter depth;
    private final TradeTapeWriter tape;

    public EventConsumer(CandleWriter candles, DepthWriter depth, TradeTapeWriter tape) {
        this.candles = candles;
        this.depth = depth;
        this.tape = tape;
    }

    @KafkaListener(topics = Topics.SPOT_EVENTS)
    public void onEvents(List<ConsumerRecord<String, byte[]>> records, Acknowledgment ack) {
        List<TradeTick> ticks = new ArrayList<>(records.size());
        List<LevelDelta> deltas = new ArrayList<>(records.size());
        List<TapeEntry> prints = new ArrayList<>(records.size());

        for (ConsumerRecord<String, byte[]> record : records) {
            Event event;
            try {
                event = Event.parseFrom(record.value());
            } catch (InvalidProtocolBufferException e) {
                log.error("skipping malformed event at partition {} offset {}",
                        record.partition(), record.offset(), e);
                continue;
            }
            if (event.getPayloadCase() == Event.PayloadCase.TRADE_EXECUTED) {
                ticks.add(toTick(event));
                prints.add(toTapeEntry(event));
            }
            deltas.addAll(toDeltas(event));
        }

        try {
            candles.apply(ticks);
            depth.apply(deltas);
            tape.apply(prints);
        } catch (RuntimeException e) {
            log.error("failed to build market data for a batch of {} events; handing it back "
                    + "to be read again", records.size(), e);
            ack.nack(0, RETRY_AFTER);
            return;
        }
        ack.acknowledge();
    }

    private static TapeEntry toTapeEntry(Event event) {
        TradeExecuted trade = event.getTradeExecuted();
        return new TapeEntry(MARKET, event.getSymbol(), new PublicTrade(
                event.getSequence(),
                trade.getPrice(),
                trade.getQuantity(),
                trade.getQuoteQuantity(),
                trade.getTakerSide() == Side.SIDE_BUY ? "BUY" : "SELL",
                microsToInstant(event.getTimestampUs())));
    }

    private static TradeTick toTick(Event event) {
        TradeExecuted trade = event.getTradeExecuted();
        return new TradeTick(MARKET, event.getSymbol(), event.getSequence(),
                microsToInstant(event.getTimestampUs()),
                trade.getPrice(), trade.getQuantity(), trade.getQuoteQuantity());
    }

    /** Only quantity that was on the book leaves it; an amend moves two levels (docs/reference/depth-fold.md). */
    private static List<LevelDelta> toDeltas(Event event) {
        if (event.getPayloadCase() == Event.PayloadCase.ORDER_AMENDED) {
            OrderAmended amended = event.getOrderAmended();
            if (amended.getPendingTrigger()) {
                return List.of();
            }
            BookSide side = sideOf(amended.getSide());
            if (amended.getOldPrice() == amended.getNewPrice()) {
                long change = amended.getRestingQuantity() - amended.getOldRemainingQuantity();
                return change == 0 ? List.of()
                        : nonNull(delta(event, side, amended.getNewPrice(), change));
            }
            List<LevelDelta> legs = new ArrayList<>(nonNull(
                    delta(event, side, amended.getOldPrice(), -amended.getOldRemainingQuantity())));
            if (amended.getRestingQuantity() > 0) {
                legs.addAll(nonNull(delta(event, side, amended.getNewPrice(), amended.getRestingQuantity())));
            }
            return legs;
        }
        return nonNull(toDelta(event));
    }

    private static List<LevelDelta> nonNull(LevelDelta delta) {
        return delta == null ? List.of() : List.of(delta);
    }

    private static LevelDelta toDelta(Event event) {
        return switch (event.getPayloadCase()) {
            case ORDER_ACCEPTED -> {
                OrderAccepted accepted = event.getOrderAccepted();
                yield accepted.hasPrice() && accepted.getRestingQuantity() > 0
                        ? delta(event, sideOf(accepted.getSide()), accepted.getPrice(),
                                accepted.getRestingQuantity())
                        : null;
            }
            case TRADE_EXECUTED -> {
                TradeExecuted trade = event.getTradeExecuted();
                yield delta(event, makerSideOf(trade.getTakerSide()), trade.getPrice(),
                        -trade.getQuantity());
            }
            case ORDER_CANCELED -> {
                OrderCanceled canceled = event.getOrderCanceled();
                yield canceled.getRested() && canceled.hasPrice() && canceled.getCanceledQuantity() > 0
                        ? delta(event, sideOf(canceled.getSide()), canceled.getPrice(),
                                -canceled.getCanceledQuantity())
                        : null;
            }
            default -> null;
        };
    }

    private static LevelDelta delta(Event event, BookSide side, long price, long quantityDelta) {
        return side == null ? null
                : new LevelDelta(MARKET, event.getSymbol(), event.getSequence(),
                        side, price, quantityDelta);
    }

    private static BookSide sideOf(Side side) {
        return switch (side) {
            case SIDE_BUY -> BookSide.BID;
            case SIDE_SELL -> BookSide.ASK;
            default -> null;
        };
    }

    private static BookSide makerSideOf(Side takerSide) {
        return switch (takerSide) {
            case SIDE_BUY -> BookSide.ASK;
            case SIDE_SELL -> BookSide.BID;
            default -> null;
        };
    }

    private static Instant microsToInstant(long timestampUs) {
        return Instant.EPOCH.plus(timestampUs, ChronoUnit.MICROS);
    }
}
