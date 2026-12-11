package com.exchange.spot.stream;

import com.exchange.marketdata.stream.WsMessage;
import com.exchange.wallet.asset.AssetNames;
import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Settlement;
import com.google.protobuf.InvalidProtocolBufferException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class SettlementConsumer {

    private static final Logger log = LoggerFactory.getLogger(SettlementConsumer.class);

    private final UserFanout sockets;
    private final AssetNames assetNames;

    public SettlementConsumer(UserFanout sockets, AssetNames assetNames) {
        this.sockets = sockets;
        this.assetNames = assetNames;
    }

    @KafkaListener(topics = Topics.SPOT_SETTLEMENTS,
            groupId = "#{@settlementConsumerGroup.id}",
            properties = {"auto.offset.reset=latest"})
    public void onSettlement(ConsumerRecord<String, byte[]> record) {
        Settlement settlement;
        try {
            settlement = Settlement.parseFrom(record.value());
        } catch (InvalidProtocolBufferException e) {
            log.error("skipping malformed settlement at partition {} offset {}",
                    record.partition(), record.offset(), e);
            return;
        }

        long userId = settlement.getUserId();
        switch (settlement.getPayloadCase()) {
            case BALANCE_CHANGED -> assetNames.of(settlement.getBalanceChanged().getAssetId())
                    .ifPresentOrElse(
                            asset -> sockets.sendTo(userId, WsMessage.push("balanceChanged",
                                    BalanceChangedData.of(settlement.getBalanceChanged(), asset))),
                            () -> log.warn("unknown asset {} in a balance change for user {}",
                                    settlement.getBalanceChanged().getAssetId(), userId));
            case FILL_SETTLED -> sockets.sendTo(userId, WsMessage.push("fill",
                    FillData.of(settlement.getFillSettled(),
                            assetNames.of(settlement.getFillSettled().getFeeAssetId())
                                    .orElse(null))));
            default -> { }
        }
    }
}
