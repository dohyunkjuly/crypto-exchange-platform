package com.exchange.marketdata.stream;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Event;
import com.google.protobuf.InvalidProtocolBufferException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class MarketWsConsumer {

    private static final Logger log = LoggerFactory.getLogger(MarketWsConsumer.class);

    private final MarketFanout sockets;

    public MarketWsConsumer(MarketFanout sockets) {
        this.sockets = sockets;
    }

    @KafkaListener(topics = Topics.SPOT_EVENTS,
            groupId = "#{@marketWsConsumerGroup.id}",
            properties = {"auto.offset.reset=latest"})
    public void onEvent(ConsumerRecord<String, byte[]> record) {
        Event event;
        try {
            event = Event.parseFrom(record.value());
        } catch (InvalidProtocolBufferException e) {
            log.error("skipping malformed event at partition {} offset {}",
                    record.partition(), record.offset(), e);
            return;
        }
        if (event.getPayloadCase() != Event.PayloadCase.TRADE_EXECUTED) {
            return;
        }
        sockets.broadcast(Subscription.of(TradeChannel.NAME, event.getSymbol()),
                WsMessage.push(TradeChannel.NAME, TradeData.of(event)));
    }
}
