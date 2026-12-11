package com.exchange.spot.settlement.trade;

import com.exchange.common.id.Ulid;
import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.FillSettled;
import com.exchange.contracts.spot.v1.Settlement;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.spot.trade.SpotTrade;
import com.google.protobuf.ByteString;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class FillSettledPublisher {

    private static final Logger log = LoggerFactory.getLogger(FillSettledPublisher.class);

    private static final int QUEUE_CAPACITY = 10_000;

    private final KafkaTemplate<String, byte[]> kafka;

    private final ThreadPoolExecutor publisher = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            runnable -> {
                Thread thread = new Thread(runnable, "fill-settled-publisher");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.DiscardOldestPolicy());

    public FillSettledPublisher(KafkaTemplate<String, byte[]> kafka) {
        this.kafka = kafka;
    }

    void publishAfterCommit(String symbol, List<SpotTrade> newTrades) {
        if (newTrades.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            log.warn("no active transaction; not announcing {} settled fills", newTrades.size());
            return;
        }
        List<SpotTrade> trades = List.copyOf(newTrades);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                trades.forEach(trade -> submit(symbol, trade));
            }
        });
    }

    private void submit(String symbol, SpotTrade trade) {
        publish(symbol, trade, trade.getBuyerUserId(), trade.getBuyerOrderId(), Side.SIDE_BUY,
                trade.isBuyerIsMaker(), trade.getBuyerFee(), trade.getBuyerFeeAssetId());
        publish(symbol, trade, trade.getSellerUserId(), trade.getSellerOrderId(), Side.SIDE_SELL,
                !trade.isBuyerIsMaker(), trade.getSellerFee(), trade.getSellerFeeAssetId());
    }

    private void publish(String symbol, SpotTrade trade, Long userId, java.util.UUID orderId,
                         Side side, boolean isMaker, long fee, Long feeAssetId) {
        publisher.execute(() -> {
            try {
                FillSettled.Builder fill = FillSettled.newBuilder()
                        .setTradeId(bytes(trade.getId()))
                        .setOrderId(bytes(orderId))
                        .setSymbol(symbol)
                        .setPrice(trade.getPrice())
                        .setQuantity(trade.getQuantity())
                        .setQuoteQuantity(trade.getQuoteQuantity())
                        .setSide(side)
                        .setIsMaker(isMaker)
                        .setFee(fee);
                if (feeAssetId != null) {
                    fill.setFeeAssetId(feeAssetId);
                }
                Settlement message = Settlement.newBuilder()
                        .setUserId(userId)
                        .setTimestampUs(Instant.now().toEpochMilli() * 1_000)
                        .setFillSettled(fill)
                        .build();
                kafka.send(Topics.SPOT_SETTLEMENTS, Long.toString(userId), message.toByteArray());
            } catch (RuntimeException e) {
                log.warn("could not announce a settled fill for user {} trade {}; the trade "
                        + "itself is committed and readable over REST", userId, trade.getId(), e);
            }
        });
    }

    private static ByteString bytes(java.util.UUID id) {
        return ByteString.copyFrom(Ulid.toBytes(id));
    }

    @PreDestroy
    void shutdown() {
        publisher.shutdownNow();
    }
}
