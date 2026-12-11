package com.exchange.spot.matching.engine;

import com.exchange.contracts.spot.v1.AmendOrder;
import com.exchange.contracts.spot.v1.AmendRejectReason;
import com.exchange.contracts.spot.v1.BookSnapshot;
import com.exchange.contracts.spot.v1.CancelAllOrders;
import com.exchange.contracts.spot.v1.CancelScope;
import com.exchange.contracts.spot.v1.CancelOrder;
import com.exchange.contracts.spot.v1.CancelReason;
import com.exchange.contracts.spot.v1.Command;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.contracts.spot.v1.OrderAccepted;
import com.exchange.contracts.spot.v1.OrderAmendRejected;
import com.exchange.contracts.spot.v1.OrderAmended;
import com.exchange.contracts.spot.v1.OrderCanceled;
import com.exchange.contracts.spot.v1.OrderRejected;
import com.exchange.contracts.spot.v1.OrderStatus;
import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.PlaceOrder;
import com.exchange.contracts.spot.v1.RejectReason;
import com.exchange.contracts.spot.v1.SelfTradePreventionMode;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TimeInForce;
import com.exchange.contracts.spot.v1.SymbolSnapshot;
import com.exchange.contracts.spot.v1.TradeExecuted;
import com.exchange.spot.matching.book.AmendResult;
import com.exchange.spot.matching.book.Fill;
import com.exchange.spot.matching.book.MatchResult;
import com.exchange.spot.matching.book.Order;
import com.exchange.spot.matching.trigger.PendingOrder;
import com.exchange.spot.matching.snapshot.SnapshotCodec;
import com.exchange.spot.matching.trigger.TriggerAmendResult;
import com.exchange.spot.matching.trigger.TriggerBook;
import com.google.protobuf.ByteString;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A pure function of the command log, with no clock: ids, sequences and timestamps all derive from the input,
 * so a replay yields byte-identical events, which recovery depends on. Not thread safe.
 */
public final class MatchingEngine {

    private static final int MAX_CASCADE_ROUNDS = 8;

    private static final Logger log = LoggerFactory.getLogger(MatchingEngine.class);

    private final Map<String, SymbolState> states = new HashMap<>();

    public List<Event> handle(Command command) {
        return handle(command, 0);
    }

    public List<Event> handle(Command command, int partition) {
        SymbolState state = states.computeIfAbsent(command.getSymbol(),
                symbol -> new SymbolState(symbol, partition));
        List<Event> events = new ArrayList<>();

        // A repeated command emits nothing: a market order matched twice is two sets of real trades.
        if (!state.firstSightOf(command.getCommandId())) {
            log.warn("skipping repeated command {} for {}",
                    describe(command.getCommandId()), command.getSymbol());
            return events;
        }

        switch (command.getPayloadCase()) {
            case PLACE_ORDER -> placeOrder(state, command, events);
            case CANCEL_ORDER -> cancelOrder(state, command, events);
            case CANCEL_ALL_ORDERS -> cancelAll(state, command, events);
            case AMEND_ORDER -> amendOrder(state, command, events);
            case PAYLOAD_NOT_SET -> { /* nothing to do; a producer bug, not an order */ }
        }
        return events;
    }

    private void placeOrder(SymbolState state, Command command, List<Event> events) {
        PlaceOrder request = command.getPlaceOrder();
        UUID orderId = toUuid(request.getOrderId());

        if (request.getSide() == Side.SIDE_UNSPECIFIED
                || request.getOrderType() == OrderType.ORDER_TYPE_UNSPECIFIED) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "side and order type are required"));
            return;
        }
        if (request.getTimeInForce() == TimeInForce.TIME_IN_FORCE_FOK
                && request.getSelfTradePreventionMode()
                        == SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_BOTH) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "EXPIRE_BOTH cannot be combined with FOK"));
            return;
        }

        boolean tifGiven = request.getTimeInForce() != TimeInForce.TIME_IN_FORCE_UNSPECIFIED;
        if (request.getOrderType() == OrderType.ORDER_TYPE_MARKET ? tifGiven : !tifGiven) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    request.getOrderType() == OrderType.ORDER_TYPE_MARKET
                            ? "a market order fills immediately and cannot carry a time in force"
                            : "time in force is required"));
            return;
        }

        if (request.hasQuoteOrderQty() && !isQuoteQuantityEligible(request.getOrderType())) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "quote_order_qty is only valid on a market order or a plain "
                            + "stop-loss/take-profit"));
            return;
        }
        if (isQuoteQuantityEligible(request.getOrderType())) {
            boolean isBuy = request.getSide() == Side.SIDE_BUY;
            if (isBuy != request.hasQuoteOrderQty()) {
                events.add(rejection(state, command, orderId, request,
                        RejectReason.REJECT_REASON_UNSPECIFIED,
                        isBuy ? "a market-firing BUY requires quote_order_qty"
                              : "a market-firing SELL cannot use quote_order_qty"));
                return;
            }
            if (isBuy && request.getQuantity() > 0) {
                events.add(rejection(state, command, orderId, request,
                        RejectReason.REJECT_REASON_UNSPECIFIED,
                        "quantity and quote_order_qty are mutually exclusive"));
                return;
            }
        }
        if (!request.hasQuoteOrderQty() && request.getQuantity() <= 0) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "quantity is required"));
            return;
        }

        if (request.hasTrailingDeltaBps() && !isConditional(request.getOrderType())) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "trailing_delta_bps is only valid on a conditional order"));
            return;
        }

        if (isConditional(request.getOrderType())) {
            parkConditional(state, command, orderId, request, events);
            return;
        }

        Order order = new Order(orderId, request.getUserId(), request.getSide(),
                request.getOrderType(), request.getTimeInForce(),
                request.hasPrice() ? request.getPrice() : 0,
                request.hasQuoteOrderQty() ? request.getQuoteOrderQty() : request.getQuantity(),
                request.getMakerFeeBps(), request.getTakerFeeBps(),
                request.getSelfTradePreventionMode(), request.hasQuoteOrderQty());

        MatchResult result = state.book().submit(order);

        if (result.isRejected()) {
            events.add(rejection(state, command, orderId, request, result.rejection(), ""));
            return;
        }

        emitMatchResult(state, command, order, result,
                request.hasClientOrderId() ? request.getClientOrderId() : null, events);

        runCascade(state, command, events);
    }

    /** A refusal is an event too: settlement must return additional_locked. */
    private void amendOrder(SymbolState state, Command command, List<Event> events) {
        AmendOrder request = command.getAmendOrder();
        UUID orderId = toUuid(request.getOrderId());
        Long newPrice = request.hasNewPrice() ? request.getNewPrice() : null;
        Long newStopPrice = request.hasNewStopPrice() ? request.getNewStopPrice() : null;
        Long newQuantity = request.hasNewQuantity() ? request.getNewQuantity() : null;
        Long newQuoteQty = request.hasNewQuoteOrderQty() ? request.getNewQuoteOrderQty() : null;

        if ((newPrice != null && newPrice <= 0) || (newStopPrice != null && newStopPrice <= 0)
                || (newQuantity != null && newQuantity <= 0) || (newQuoteQty != null && newQuoteQty <= 0)
                || (newQuantity != null && newQuoteQty != null)) {
            events.add(amendRejected(state, command, request,
                    AmendRejectReason.AMEND_REJECT_REASON_FIELD_NOT_AMENDABLE));
            return;
        }

        PendingOrder parked = state.triggers().find(orderId, request.getUserId());
        if (parked != null) {
            if ((parked.isQuoteQuantity() ? newQuantity : newQuoteQty) != null) {
                events.add(amendRejected(state, command, request,
                        AmendRejectReason.AMEND_REJECT_REASON_FIELD_NOT_AMENDABLE));
                return;
            }
            TriggerAmendResult result = state.triggers().amend(orderId, newStopPrice, newPrice,
                    parked.isQuoteQuantity() ? newQuoteQty : newQuantity, state.lastTradePrice());
            if (result.isRejected()) {
                events.add(amendRejected(state, command, request, result.rejection()));
                return;
            }
            PendingOrder before = result.before();
            PendingOrder after = result.after();
            OrderAmended.Builder amended = amendedBuilder(request, after.side())
                    .setOldRemainingQuantity(before.quantity())
                    .setNewRemainingQuantity(after.quantity())
                    .setNewQuantity(after.quantity())
                    .setPendingTrigger(true);
            if (after.limitPrice() > 0) {
                amended.setOldPrice(before.limitPrice()).setNewPrice(after.limitPrice());
            }
            if (!after.isTrailing()) {
                amended.setOldStopPrice(before.stopPrice()).setNewStopPrice(after.stopPrice());
            }
            events.add(event(state, command).setOrderAmended(amended).build());
            return;
        }

        Order resting = state.book().find(orderId);
        if (resting == null || resting.userId() != request.getUserId()) {
            events.add(amendRejected(state, command, request,
                    AmendRejectReason.AMEND_REJECT_REASON_ORDER_NOT_FOUND));
            return;
        }
        if (newStopPrice != null || newQuoteQty != null) {
            events.add(amendRejected(state, command, request,
                    AmendRejectReason.AMEND_REJECT_REASON_FIELD_NOT_AMENDABLE));
            return;
        }
        AmendResult result = state.book().amend(orderId, newPrice, newQuantity);
        if (result.isRejected()) {
            events.add(amendRejected(state, command, request, result.rejection()));
            return;
        }
        Order order = result.order();
        MatchResult match = result.match();
        events.add(event(state, command).setOrderAmended(amendedBuilder(request, order.side())
                .setOldPrice(result.oldPrice())
                .setNewPrice(order.price())
                .setOldRemainingQuantity(result.oldRemaining())
                .setNewRemainingQuantity(result.newRemaining())
                .setNewQuantity(order.quantity())
                .setPriorityKept(result.priorityKept())
                .setRestingQuantity(match == null ? result.newRemaining() : match.restingQuantity()))
                .build());
        if (match != null) {
            // OrderAmended already said what rests: an OrderAccepted would add the quantity to depth twice.
            emitMatchResult(state, command, order, match,
                    request.hasClientOrderId() ? request.getClientOrderId() : null, events, false);
            runCascade(state, command, events);
        }
    }

    private static OrderAmended.Builder amendedBuilder(AmendOrder request, Side side) {
        OrderAmended.Builder builder = OrderAmended.newBuilder()
                .setOrderId(request.getOrderId())
                .setUserId(request.getUserId())
                .setSide(side)
                .setAdditionalLocked(request.getAdditionalLocked());
        if (request.hasClientOrderId()) {
            builder.setClientOrderId(request.getClientOrderId());
        }
        return builder;
    }

    private Event amendRejected(SymbolState state, Command command, AmendOrder request,
                                AmendRejectReason reason) {
        OrderAmendRejected.Builder builder = OrderAmendRejected.newBuilder()
                .setOrderId(request.getOrderId())
                .setUserId(request.getUserId())
                .setReason(reason)
                .setAdditionalLocked(request.getAdditionalLocked());
        if (request.hasClientOrderId()) {
            builder.setClientOrderId(request.getClientOrderId());
        }
        return event(state, command).setOrderAmendRejected(builder).build();
    }

    private void emitMatchResult(SymbolState state, Command command, Order order,
                                 MatchResult result, String clientOrderId,
                                 List<Event> events) {
        emitMatchResult(state, command, order, result, clientOrderId, events, true);
    }

    private void emitMatchResult(SymbolState state, Command command, Order order,
                                 MatchResult result, String clientOrderId,
                                 List<Event> events, boolean announceRest) {
        // Self-trade prevention removed these first, so consumers must see them leave the book before the fills.
        for (Order expired : result.expiredMakers()) {
            events.add(event(state, command).setOrderCanceled(OrderCanceled.newBuilder()
                    .setOrderId(toBytes(expired.id()))
                    .setUserId(expired.userId())
                    .setReason(CancelReason.CANCEL_REASON_SELF_TRADE_PREVENTION)
                    .setCanceledQuantity(expired.remaining())
                    .setFilledQuantity(expired.filled())
                    .setPrice(expired.price())
                    .setSide(expired.side())
                    .setRested(true)).build());
        }

        for (Fill fill : result.fills()) {
            state.recordTrade(fill.price());
            events.add(tradeExecuted(state, command, order, fill));
        }

        if (announceRest && result.isRested()) {
            OrderAccepted.Builder accepted = OrderAccepted.newBuilder()
                    .setOrderId(toBytes(order.id()))
                    .setUserId(order.userId())
                    .setSide(order.side())
                    .setOrderType(order.type())
                    .setTimeInForce(order.timeInForce())
                    .setQuantity(order.quantity())
                    .setRestingQuantity(result.restingQuantity());
            if (order.price() > 0) {
                accepted.setPrice(order.price());
            }
            if (clientOrderId != null) {
                accepted.setClientOrderId(clientOrderId);
            }
            events.add(event(state, command).setOrderAccepted(accepted).build());
        }

        if (result.canceledQuantity() > 0) {
            OrderCanceled.Builder canceled = OrderCanceled.newBuilder()
                    .setOrderId(toBytes(order.id()))
                    .setUserId(order.userId())
                    .setReason(result.takerExpiredBySelfTrade()
                            ? CancelReason.CANCEL_REASON_SELF_TRADE_PREVENTION
                            : CancelReason.CANCEL_REASON_IOC_REMAINDER)
                    .setCanceledQuantity(result.canceledQuantity())
                    .setFilledQuantity(order.filled())
                    .setSide(order.side());
            if (order.price() > 0) {
                canceled.setPrice(order.price());
            }
            if (clientOrderId != null) {
                canceled.setClientOrderId(clientOrderId);
            }
            events.add(event(state, command).setOrderCanceled(canceled).build());
        }
    }

    private static final int MIN_TRAILING_DELTA_BPS = 10;
    private static final int MAX_TRAILING_DELTA_BPS = 2_000;

    private void parkConditional(SymbolState state, Command command, UUID orderId,
                                 PlaceOrder request, List<Event> events) {
        if (request.hasTrailingDeltaBps()
                && (request.getTrailingDeltaBps() < MIN_TRAILING_DELTA_BPS
                        || request.getTrailingDeltaBps() > MAX_TRAILING_DELTA_BPS)) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "trailing_delta_bps must be between " + MIN_TRAILING_DELTA_BPS
                            + " and " + MAX_TRAILING_DELTA_BPS));
            return;
        }
        if (request.hasStopPrice() && request.getStopPrice() <= 0) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "stop_price must be positive"));
            return;
        }
        if (!request.hasTrailingDeltaBps() && !request.hasStopPrice()) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_UNSPECIFIED,
                    "a conditional order needs a stop price"));
            return;
        }

        PendingOrder pending = new PendingOrder(orderId, request.getUserId(),
                request.getSide(), request.getOrderType(), request.getTimeInForce(),
                request.hasStopPrice() ? request.getStopPrice() : 0,
                request.hasPrice() ? request.getPrice() : 0,
                request.hasQuoteOrderQty() ? request.getQuoteOrderQty() : request.getQuantity(),
                request.getMakerFeeBps(), request.getTakerFeeBps(),
                request.hasClientOrderId() ? request.getClientOrderId() : null,
                request.getSelfTradePreventionMode(),
                request.hasTrailingDeltaBps() ? request.getTrailingDeltaBps() : 0,
                request.hasQuoteOrderQty());

        if (TriggerBook.wouldTriggerImmediately(pending, state.lastTradePrice())) {
            events.add(rejection(state, command, orderId, request,
                    RejectReason.REJECT_REASON_WOULD_TRIGGER_IMMEDIATELY,
                    state.hasTraded()
                            ? "the stop price is already on the wrong side of the market"
                            : "this market has not traded, so there is no price to trigger on"));
            return;
        }

        if (pending.isTrailing() && pending.stopPrice() <= 0) {
            state.triggers().activateTrailing(pending, state.lastTradePrice());
        } else {
            state.triggers().park(pending);
        }

        OrderAccepted.Builder accepted = OrderAccepted.newBuilder()
                .setOrderId(toBytes(orderId))
                .setUserId(pending.userId())
                .setSide(pending.side())
                .setOrderType(pending.type())
                .setTimeInForce(pending.timeInForce())
                .setQuantity(pending.quantity())
                .setRestingQuantity(0);
        if (pending.limitPrice() > 0) {
            accepted.setPrice(pending.limitPrice());
        }
        if (pending.clientOrderId() != null) {
            accepted.setClientOrderId(pending.clientOrderId());
        }
        accepted.setPendingTrigger(true);
        if (pending.stopPrice() > 0) {
            accepted.setStopPrice(pending.stopPrice());
        }
        if (pending.isTrailing()) {
            accepted.setTrailingDeltaBps(pending.trailingDeltaBps());
        }
        if (pending.isQuoteQuantity()) {
            accepted.setQuoteOrderQty(pending.quantity());
        }
        events.add(event(state, command).setOrderAccepted(accepted).build());
    }

    private void runCascade(SymbolState state, Command command, List<Event> events) {
        for (int round = 0; round < MAX_CASCADE_ROUNDS; round++) {
            List<PendingOrder> fired = state.triggers().onPrice(state.lastTradePrice());
            if (fired.isEmpty()) {
                return;
            }
            long priceBefore = state.lastTradePrice();

            for (PendingOrder pending : fired) {
                Order triggered = pending.toActiveOrder();
                MatchResult result = state.book().submit(triggered);
                emitMatchResult(state, command, triggered, result,
                        pending.clientOrderId(), events);
            }
            if (state.lastTradePrice() == priceBefore) {
                return;
            }
        }
    }

    private Event tradeExecuted(SymbolState state, Command command, Order taker, Fill fill) {
        Event.Builder builder = event(state, command);
        return builder.setTradeExecuted(TradeExecuted.newBuilder()
                .setTradeId(toBytes(state.tradeId(command.getTimestampUs())))
                .setTakerOrderId(toBytes(taker.id()))
                .setMakerOrderId(toBytes(fill.makerOrderId()))
                .setTakerUserId(taker.userId())
                .setMakerUserId(fill.makerUserId())
                .setTakerSide(taker.side())
                .setPrice(fill.price())
                .setQuantity(fill.quantity())
                .setQuoteQuantity(fill.quoteQuantity())
                .setTakerFeeBps(taker.takerFeeBps())
                .setMakerFeeBps(fill.makerFeeBps())
                .setTakerLimitPrice(taker.price())
                .setTakerRemainingQuantity(taker.remaining())
                .setMakerRemainingQuantity(fill.makerRemaining())
                .setTakerStatus(taker.isFilled()
                        ? OrderStatus.ORDER_STATUS_FILLED
                        : OrderStatus.ORDER_STATUS_PARTIALLY_FILLED)
                .setMakerStatus(fill.makerFullyFilled()
                        ? OrderStatus.ORDER_STATUS_FILLED
                        : OrderStatus.ORDER_STATUS_PARTIALLY_FILLED))
                .build();
    }

    private void cancelOrder(SymbolState state, Command command, List<Event> events) {
        CancelOrder request = command.getCancelOrder();
        UUID orderId = toUuid(request.getOrderId());

        PendingOrder pending = state.triggers().cancel(orderId);
        if (pending != null) {
            events.add(event(state, command).setOrderCanceled(OrderCanceled.newBuilder()
                    .setOrderId(toBytes(pending.id()))
                    .setUserId(pending.userId())
                    .setReason(CancelReason.CANCEL_REASON_USER_REQUESTED)
                    .setCanceledQuantity(pending.quantity())
                    .setFilledQuantity(0)
                    .setSide(pending.side())).build());
            return;
        }

        Order removed = state.book().cancel(orderId);

        if (removed == null) {
            return;
        }
        events.add(canceled(state, command, removed, CancelReason.CANCEL_REASON_USER_REQUESTED,
                request.hasClientOrderId() ? request.getClientOrderId() : null));
    }

    private void cancelAll(SymbolState state, Command command, List<Event> events) {
        CancelAllOrders request = command.getCancelAllOrders();
        Side side = request.getSide() == Side.SIDE_UNSPECIFIED ? null : request.getSide();
        OrderType type = request.getOrderType() == OrderType.ORDER_TYPE_UNSPECIFIED
                ? null : request.getOrderType();
        CancelScope scope = request.getScope();

        if (scope != CancelScope.CANCEL_SCOPE_BOOK) {
            for (PendingOrder pending : state.triggers().cancelAllFor(request.getUserId(), side, type)) {
                events.add(event(state, command).setOrderCanceled(OrderCanceled.newBuilder()
                        .setOrderId(toBytes(pending.id()))
                        .setUserId(pending.userId())
                        .setReason(CancelReason.CANCEL_REASON_USER_REQUESTED)
                        .setCanceledQuantity(pending.quantity())
                        .setFilledQuantity(0)
                        .setSide(pending.side())).build());
            }
        }
        if (scope != CancelScope.CANCEL_SCOPE_TRIGGERS) {
            for (Order removed : state.book().cancelAllFor(request.getUserId(), side, type)) {
                events.add(canceled(state, command, removed,
                        CancelReason.CANCEL_REASON_USER_REQUESTED, null));
            }
        }
    }

    private Event canceled(SymbolState state, Command command, Order order,
                           CancelReason reason, String clientOrderId) {
        OrderCanceled.Builder builder = OrderCanceled.newBuilder()
                .setOrderId(toBytes(order.id()))
                .setUserId(order.userId())
                .setReason(reason)
                .setCanceledQuantity(order.remaining())
                .setFilledQuantity(order.filled())
                .setSide(order.side())
                .setRested(true);
        if (order.price() > 0) {
            builder.setPrice(order.price());
        }
        if (clientOrderId != null) {
            builder.setClientOrderId(clientOrderId);
        }
        return event(state, command).setOrderCanceled(builder).build();
    }

    private Event rejection(SymbolState state, Command command, UUID orderId,
                            PlaceOrder request, RejectReason reason, String message) {
        OrderRejected.Builder builder = OrderRejected.newBuilder()
                .setOrderId(toBytes(orderId))
                .setUserId(request.getUserId())
                .setReason(reason)
                .setMessage(message);
        if (request.hasClientOrderId()) {
            builder.setClientOrderId(request.getClientOrderId());
        }
        return event(state, command).setOrderRejected(builder).build();
    }

    private Event.Builder event(SymbolState state, Command command) {
        return Event.newBuilder()
                .setSymbol(state.symbol())
                .setSequence(state.nextSequence())
                .setTimestampUs(command.getTimestampUs())
                .setCommandId(command.getCommandId());
    }

    private static boolean isConditional(OrderType type) {
        return switch (type) {
            case ORDER_TYPE_STOP_LOSS, ORDER_TYPE_STOP_LOSS_LIMIT,
                 ORDER_TYPE_TAKE_PROFIT, ORDER_TYPE_TAKE_PROFIT_LIMIT -> true;
            default -> false;
        };
    }

    private static boolean isQuoteQuantityEligible(OrderType type) {
        return type == OrderType.ORDER_TYPE_MARKET
                || type == OrderType.ORDER_TYPE_STOP_LOSS
                || type == OrderType.ORDER_TYPE_TAKE_PROFIT;
    }

    public static UUID toUuid(ByteString bytes) {
        ByteBuffer buffer = bytes.asReadOnlyByteBuffer();
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static Object describe(ByteString id) {
        return id.size() == 16 ? toUuid(id) : id;
    }

    public static ByteString toBytes(UUID uuid) {
        ByteBuffer buffer = ByteBuffer.allocate(16);
        buffer.putLong(uuid.getMostSignificantBits());
        buffer.putLong(uuid.getLeastSignificantBits());
        return ByteString.copyFrom(buffer.array());
    }

    public BookSnapshot snapshot(int partition, long offset, long timestampUs) {
        BookSnapshot.Builder builder = BookSnapshot.newBuilder()
                .setPartition(partition)
                .setOffset(offset)
                .setTimestampUs(timestampUs);
        for (SymbolState state : states.values()) {
            // Only this partition's symbols: a snapshot is restored against one seek position.
            if (state.partition() != partition) {
                continue;
            }
            builder.addSymbols(SnapshotCodec.capture(
                    state.symbol(), state.currentSequence(), state.lastTradePrice(),
                    state.book().snapshotOrders(), state.triggers().snapshotPending(),
                    state.triggers().snapshotTrailing(), state.recentCommandIds()));
        }
        return builder.build();
    }

    public void restore(BookSnapshot snapshot) {
        for (SymbolSnapshot symbolSnapshot : snapshot.getSymbolsList()) {
            if (states.containsKey(symbolSnapshot.getSymbol())) {
                throw new IllegalStateException(
                        "restoring " + symbolSnapshot.getSymbol() + ", which already has state");
            }
            SymbolState state = states.computeIfAbsent(symbolSnapshot.getSymbol(),
                    symbol -> new SymbolState(symbol, snapshot.getPartition()));
            state.book().restore(SnapshotCodec.restingFrom(symbolSnapshot));
            state.triggers().restore(SnapshotCodec.pendingFrom(symbolSnapshot));
            state.triggers().restoreTrailing(SnapshotCodec.trailingFrom(symbolSnapshot));
            state.restoreCounters(symbolSnapshot.getSequence(),
                    symbolSnapshot.getLastTradePrice(), symbolSnapshot.getRecentCommandIdsList());
        }
    }

    public int symbolCount() {
        return states.size();
    }
}
