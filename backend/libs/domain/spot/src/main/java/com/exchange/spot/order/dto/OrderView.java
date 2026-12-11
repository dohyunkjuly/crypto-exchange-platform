package com.exchange.spot.order.dto;

import com.exchange.common.money.Money;
import com.exchange.contracts.spot.v1.OrderAccepted;
import com.exchange.spot.order.OrderType;
import com.exchange.spot.order.Side;
import com.exchange.spot.order.SpotOrder;
import java.time.Instant;

public record OrderView(String orderId,
                        String clientOrderId,
                        String symbol,
                        String side,
                        String orderType,
                        String timeInForce,
                        String status,
                        String price,
                        String stopPrice,
                        Integer trailingDeltaBps,
                        String triggerDirection,
                        String quantity,
                        String quoteOrderQty,
                        String filledQuantity,
                        String remainingQuantity,
                        String cumulativeQuoteQuantity,
                        String averageFillPrice,
                        String rejectReason,
                        Instant createdAt,
                        Instant updatedAt,
                        boolean amendPending) {

    public static OrderView of(OrderDetail detail) {
        SpotOrder order = detail.order();
        return new OrderView(order.getId().toString(),
                order.getClientOrderId(),
                detail.symbol(),
                order.getSide().name(),
                order.getOrderType().name(),
                order.getTimeInForce() == null ? null : order.getTimeInForce().name(),
                order.getStatus().name(),
                money(order.getPrice()),
                money(order.getStopPrice()),
                order.getTrailingDeltaBps(),
                triggerDirection(order.getOrderType(), order.getSide()),
                order.getQuoteOrderQty() == null ? Money.toDecimal(order.getQuantity()) : null,
                money(order.getQuoteOrderQty()),
                Money.toDecimal(order.getFilledQuantity()),
                remaining(order),
                Money.toDecimal(order.getCumulativeQuoteQuantity()),
                Money.toDecimal(order.averageFillPrice()),
                order.getRejectReason(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.isAmendPending());
    }

    public static OrderView accepted(String orderId, String symbol, OrderAccepted accepted,
                                     String status, Instant at) {
        OrderType type = OrderType.valueOf(accepted.getOrderType().name().replace("ORDER_TYPE_", ""));
        Side side = Side.valueOf(accepted.getSide().name().replace("SIDE_", ""));
        var tif = accepted.getTimeInForce();
        boolean quoteSized = accepted.hasQuoteOrderQty();
        String quantity = quoteSized ? null : Money.toDecimal(accepted.getQuantity());
        return new OrderView(orderId,
                accepted.hasClientOrderId() ? accepted.getClientOrderId() : null,
                symbol,
                side.name(),
                type.name(),
                tif == com.exchange.contracts.spot.v1.TimeInForce.TIME_IN_FORCE_UNSPECIFIED
                        ? null : tif.name().replace("TIME_IN_FORCE_", ""),
                status,
                accepted.hasPrice() ? Money.toDecimal(accepted.getPrice()) : null,
                accepted.hasStopPrice() ? Money.toDecimal(accepted.getStopPrice()) : null,
                accepted.hasTrailingDeltaBps() ? accepted.getTrailingDeltaBps() : null,
                triggerDirection(type, side),
                quantity,
                quoteSized ? Money.toDecimal(accepted.getQuoteOrderQty()) : null,
                Money.toDecimal(0L),
                quantity,
                Money.toDecimal(0L),
                Money.toDecimal(0L),
                null,
                at,
                at,
                false);
    }

    static String triggerDirection(OrderType type, Side side) {
        return switch (type) {
            case STOP_LOSS, STOP_LOSS_LIMIT -> side == Side.SELL ? "FALL" : "RISE";
            case TAKE_PROFIT, TAKE_PROFIT_LIMIT -> side == Side.SELL ? "RISE" : "FALL";
            case LIMIT, MARKET, LIMIT_MAKER -> null;
        };
    }

    private static String remaining(SpotOrder order) {
        return order.getQuoteOrderQty() == null
                ? Money.toDecimal(order.remainingQuantity())
                : null;
    }

    private static String money(Long scaled) {
        return scaled == null ? null : Money.toDecimal(scaled);
    }
}
