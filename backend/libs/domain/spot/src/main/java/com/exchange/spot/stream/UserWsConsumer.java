package com.exchange.spot.stream;

import com.exchange.spot.order.dto.OrderView;
import com.exchange.marketdata.stream.WsMessage;
import com.exchange.common.kafka.Topics;
import com.exchange.common.id.Ulid;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.contracts.spot.v1.OrderAccepted;
import com.exchange.contracts.spot.v1.OrderAmendRejected;
import com.exchange.contracts.spot.v1.OrderAmended;
import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.OrderCanceled;
import com.exchange.contracts.spot.v1.OrderRejected;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TradeExecuted;
import com.google.protobuf.ByteString;
import com.google.protobuf.InvalidProtocolBufferException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class UserWsConsumer {

    private static final Logger log = LoggerFactory.getLogger(UserWsConsumer.class);

    private static final String TYPE = "orderUpdate";

    private final UserFanout sockets;

    public UserWsConsumer(UserFanout sockets) {
        this.sockets = sockets;
    }

    @KafkaListener(topics = Topics.SPOT_EVENTS,
            groupId = "#{@userWsConsumerGroup.id}",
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
        Instant at = microsToInstant(event.getTimestampUs());

        switch (event.getPayloadCase()) {
            case ORDER_ACCEPTED -> {
                OrderAccepted accepted = event.getOrderAccepted();
                String orderId = id(accepted.getOrderId());
                String status = accepted.getPendingTrigger() ? "PENDING_TRIGGER" : "NEW";
                send(accepted.getUserId(), new OrderUpdateData(orderId, event.getSymbol(), status,
                        null, null, null, null, null, null,
                        accepted.hasClientOrderId() ? accepted.getClientOrderId() : null, at,
                        describesWholeOrder(accepted)
                                ? OrderView.accepted(orderId, event.getSymbol(), accepted, status, at)
                                : null));
            }
            case ORDER_REJECTED -> {
                OrderRejected rejected = event.getOrderRejected();
                send(rejected.getUserId(), new OrderUpdateData(
                        id(rejected.getOrderId()), event.getSymbol(), "REJECTED",
                        null, null, null, null,
                        rejected.getReason().name(), null,
                        rejected.hasClientOrderId() ? rejected.getClientOrderId() : null, at, null));
            }
            case ORDER_CANCELED -> {
                OrderCanceled canceled = event.getOrderCanceled();
                send(canceled.getUserId(), new OrderUpdateData(
                        id(canceled.getOrderId()), event.getSymbol(), "CANCELED",
                        OrderUpdateData.decimalOrNull(canceled.getFilledQuantity()),
                        OrderUpdateData.decimalOrNull(canceled.getCanceledQuantity()),
                        null, null, null, canceled.getReason().name(),
                        canceled.hasClientOrderId() ? canceled.getClientOrderId() : null, at, null));
            }
            case ORDER_AMENDED -> {
                OrderAmended amended = event.getOrderAmended();
                long filled = amended.getNewQuantity() - amended.getNewRemainingQuantity();
                String status = amended.getPendingTrigger() ? "PENDING_TRIGGER"
                        : filled > 0 ? "PARTIALLY_FILLED" : "NEW";
                send(amended.getUserId(), new OrderUpdateData(
                        id(amended.getOrderId()), event.getSymbol(), status,
                        amended.getPendingTrigger() ? null : OrderUpdateData.decimalOrNull(filled),
                        OrderUpdateData.decimalOrNull(amended.getNewRemainingQuantity()),
                        null, null, null, null,
                        amended.hasClientOrderId() ? amended.getClientOrderId() : null, at, null,
                        OrderAmendData.of(amended)));
            }
            case ORDER_AMEND_REJECTED -> {
                OrderAmendRejected rejected = event.getOrderAmendRejected();
                send(rejected.getUserId(), new OrderUpdateData(
                        id(rejected.getOrderId()), event.getSymbol(), null,
                        null, null, null, null, null, null,
                        rejected.hasClientOrderId() ? rejected.getClientOrderId() : null, at, null,
                        OrderAmendData.of(rejected)));
            }
            // Two frames built independently: reusing one would show a user the counterparty's order.
            case TRADE_EXECUTED -> {
                TradeExecuted trade = event.getTradeExecuted();
                send(trade.getTakerUserId(), fill(event, trade, true, at));
                send(trade.getMakerUserId(), fill(event, trade, false, at));
            }
            default -> { }
        }
    }

    private static OrderUpdateData fill(Event event, TradeExecuted trade, boolean taker,
                                        Instant at) {
        return new OrderUpdateData(
                id(taker ? trade.getTakerOrderId() : trade.getMakerOrderId()),
                event.getSymbol(),
                (taker ? trade.getTakerStatus() : trade.getMakerStatus()).name()
                        .replace("ORDER_STATUS_", ""),
                null,
                OrderUpdateData.decimalOrNull(taker
                        ? trade.getTakerRemainingQuantity()
                        : trade.getMakerRemainingQuantity()),
                OrderUpdateData.decimalOrNull(trade.getPrice()),
                OrderUpdateData.decimalOrNull(trade.getQuantity()),
                null, null, null, at, null);
    }

    static boolean describesWholeOrder(OrderAccepted accepted) {
        if (accepted.getPendingTrigger()) {
            return true;
        }
        OrderType type = accepted.getOrderType();
        return (type == OrderType.ORDER_TYPE_LIMIT || type == OrderType.ORDER_TYPE_LIMIT_MAKER)
                && accepted.getRestingQuantity() == accepted.getQuantity();
    }

    private void send(long userId, OrderUpdateData update) {
        sockets.sendTo(userId, WsMessage.push(TYPE, update));
    }

    private static String id(ByteString orderId) {
        return Ulid.toUuid(orderId.toByteArray()).toString();
    }

    private static Instant microsToInstant(long timestampUs) {
        return Instant.EPOCH.plus(timestampUs, ChronoUnit.MICROS);
    }
}
