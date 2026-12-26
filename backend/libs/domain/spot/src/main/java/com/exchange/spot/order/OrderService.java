package com.exchange.spot.order;

import com.exchange.common.money.Money;
import com.exchange.contracts.spot.v1.CancelScope;
import com.exchange.common.kafka.Topics;
import com.exchange.common.id.Ulid;
import com.exchange.fee.FeeProduct;
import com.exchange.fee.FeeQueryService;
import com.exchange.fee.FeeRates;
import com.exchange.spot.limit.exchange.SpotExchangeOrderLimits;
import com.exchange.spot.limit.exchange.SpotExchangeOrderLimitsRepository;
import com.exchange.spot.limit.override.SpotUserOrderLimitOverride;
import com.exchange.spot.limit.override.SpotUserOrderLimitOverrideRepository;
import com.exchange.spot.limit.symbol.SpotSymbolUserOrderLimitOverride;
import com.exchange.spot.limit.symbol.SpotSymbolUserOrderLimitOverrideRepository;
import com.exchange.spot.order.dto.OrderDetail;
import com.exchange.spot.order.exception.OrderExceptions.AlgoOrderLimitExceededException;
import com.exchange.spot.order.exception.OrderExceptions.AmendPendingException;
import com.exchange.spot.order.exception.OrderExceptions.EngineUnavailableException;
import com.exchange.spot.order.exception.OrderExceptions.FieldNotAmendableException;
import com.exchange.spot.order.exception.OrderExceptions.FokWithExpireBothNotSupportedException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidPriceException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidQuantityException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidStopPriceException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidTrailingDeltaException;
import com.exchange.spot.order.exception.OrderExceptions.MarketOrdersDisabledException;
import com.exchange.spot.order.exception.OrderExceptions.NothingToAmendException;
import com.exchange.spot.order.exception.OrderExceptions.NotionalOutOfRangeException;
import com.exchange.spot.order.exception.OrderExceptions.OrderNotAmendableException;
import com.exchange.spot.order.exception.OrderExceptions.OrderNotCancelableException;
import com.exchange.spot.order.exception.OrderExceptions.OrderNotFoundException;
import com.exchange.spot.order.exception.OrderExceptions.OrderLimitExceededException;
import com.exchange.spot.order.exception.OrderExceptions.QuoteOrderQtyNotSupportedException;
import com.exchange.spot.order.exception.OrderExceptions.QuoteOrderQtyRequiredException;
import com.exchange.spot.order.exception.OrderExceptions.StopOrdersDisabledException;
import com.exchange.spot.order.exception.OrderExceptions.SymbolNotFoundException;
import com.exchange.spot.order.exception.OrderExceptions.SymbolNotTradingException;
import com.exchange.spot.order.exception.OrderExceptions.TimeInForceNotSupportedException;
import com.exchange.spot.outbox.CommandOutboxService;
import com.exchange.spot.outbox.SpotCommandOutbox;
import com.exchange.spot.symbol.CommandPartitions;
import com.exchange.spot.symbol.EnginePresence;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.wallet.balance.BalanceService;
import com.exchange.wallet.ledger.ReferenceType;
import com.google.protobuf.ByteString;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Does not check KYC or 2FA: each app's edge must call {@code EligibilityService.requireCanTrade} (docs/reference/trading-gate.md). */
@Service
public class OrderService {

    private static final List<OrderType> LIMIT_PRICED_TYPES = List.of(
            OrderType.LIMIT, OrderType.LIMIT_MAKER,
            OrderType.STOP_LOSS_LIMIT, OrderType.TAKE_PROFIT_LIMIT);

    private static final List<OrderType> MARKET_FIRING_TYPES = List.of(
            OrderType.MARKET, OrderType.STOP_LOSS, OrderType.TAKE_PROFIT);

    private static final int MIN_TRAILING_DELTA_BPS = 10;
    private static final int MAX_TRAILING_DELTA_BPS = 2_000;

    private static final int KAFKA_PUBLISH_TIMEOUT_SECONDS = 5;

    private final SpotOrderRepository spotOrders;
    private final SpotSymbolRepository spotSymbols;
    private final SpotExchangeOrderLimitsRepository exchangeLimits;
    private final SpotUserOrderLimitOverrideRepository userLimitOverrides;
    private final SpotSymbolUserOrderLimitOverrideRepository symbolUserLimitOverrides;
    private final FeeQueryService feeQuery;
    private final BalanceService balanceService;
    private final KafkaTemplate<String, byte[]> kafka;
    private final CommandOutboxService outbox;
    private final CommandPartitions commandPartitions;
    private final EnginePresence enginePresence;
    private final Optional<SubAccountOrderHook> subAccountHook;

    /** Not {@code @Transactional}: the transaction must end before the send. */
    private final TransactionTemplate transaction;

    public OrderService(SpotOrderRepository spotOrders, SpotSymbolRepository spotSymbols,
                        SpotExchangeOrderLimitsRepository exchangeLimits,
                        SpotUserOrderLimitOverrideRepository userLimitOverrides,
                        SpotSymbolUserOrderLimitOverrideRepository symbolUserLimitOverrides,
                        FeeQueryService feeQuery,
                        BalanceService balanceService, KafkaTemplate<String, byte[]> kafka,
                        CommandOutboxService outbox, CommandPartitions commandPartitions, EnginePresence enginePresence,
                        Optional<SubAccountOrderHook> subAccountHook,
                        PlatformTransactionManager transactionManager) {
        this.spotOrders = spotOrders;
        this.spotSymbols = spotSymbols;
        this.exchangeLimits = exchangeLimits;
        this.userLimitOverrides = userLimitOverrides;
        this.symbolUserLimitOverrides = symbolUserLimitOverrides;
        this.feeQuery = feeQuery;
        this.balanceService = balanceService;
        this.kafka = kafka;
        this.outbox = outbox;
        this.subAccountHook = subAccountHook;
        this.commandPartitions = commandPartitions;
        this.enginePresence = enginePresence;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    private record Outgoing(SpotCommandOutbox row, SpotSymbol market,
                            com.exchange.contracts.spot.v1.Command direct) {
        static final Outgoing NOTHING = new Outgoing(null, null, null);

        static Outgoing queued(SpotCommandOutbox row) {
            return new Outgoing(row, null, null);
        }

        static Outgoing direct(SpotSymbol market, com.exchange.contracts.spot.v1.Command command) {
            return new Outgoing(null, market, command);
        }
    }

    private record Placed(OrderDetail order, Outgoing outgoing) {
    }

    private record CancelledAll(int count, List<Outgoing> outgoing) {
    }

    private void send(Outgoing outgoing) {
        if (outgoing.direct() != null) {
            publishDirect(outgoing.market(), outgoing.direct());
        } else {
            outbox.handOff(outgoing.row());
        }
    }

    public OrderDetail placeOrder(Long userId, String symbol, Side side, OrderType orderType,
                           TimeInForce requestedTimeInForce, String priceDecimal,
                           String stopPriceDecimal, String quantityDecimal,
                           String quoteOrderQtyDecimal, String clientOrderId,
                           com.exchange.contracts.spot.v1.SelfTradePreventionMode
                                   selfTradePreventionMode,
                           Integer trailingDeltaBps) {
        return placeOrder(userId, null, symbol, side, orderType, requestedTimeInForce, priceDecimal,
                stopPriceDecimal, quantityDecimal, quoteOrderQtyDecimal, clientOrderId, selfTradePreventionMode,
                trailingDeltaBps);
    }

    public OrderDetail placeOrder(Long userId, Long masterId, String symbol, Side side, OrderType orderType,
                           TimeInForce requestedTimeInForce, String priceDecimal,
                           String stopPriceDecimal, String quantityDecimal,
                           String quoteOrderQtyDecimal, String clientOrderId,
                           com.exchange.contracts.spot.v1.SelfTradePreventionMode
                                   selfTradePreventionMode,
                           Integer trailingDeltaBps) {
        Placed placed = transaction.execute(status -> placeInTransaction(userId, masterId, symbol, side, orderType,
                requestedTimeInForce, priceDecimal, stopPriceDecimal, quantityDecimal,
                quoteOrderQtyDecimal, clientOrderId, selfTradePreventionMode, trailingDeltaBps, true));
        send(placed.outgoing());
        return placed.order();
    }

    public void testOrder(Long userId, Long masterId, String symbol, Side side, OrderType orderType,
                          TimeInForce requestedTimeInForce, String priceDecimal,
                          String stopPriceDecimal, String quantityDecimal,
                          String quoteOrderQtyDecimal, String clientOrderId,
                          com.exchange.contracts.spot.v1.SelfTradePreventionMode
                                  selfTradePreventionMode,
                          Integer trailingDeltaBps) {
        transaction.executeWithoutResult(status -> {
            placeInTransaction(userId, masterId, symbol, side, orderType, requestedTimeInForce, priceDecimal,
                    stopPriceDecimal, quantityDecimal, quoteOrderQtyDecimal, clientOrderId, selfTradePreventionMode,
                    trailingDeltaBps, true);
            status.setRollbackOnly();
        });
    }

    /** {@code alongside} runs in the placing transaction, before anything is sent: it must not open one or send. */
    public OrderDetail placeCopyOrder(Long userId, Long masterId, String symbol, Side side, OrderType orderType,
                                      TimeInForce timeInForce, String priceDecimal, String quantityDecimal,
                                      Consumer<OrderDetail> alongside) {
        Placed placed = transaction.execute(status -> {
            Placed made = placeInTransaction(userId, masterId, symbol, side, orderType, timeInForce,
                    priceDecimal, null, quantityDecimal, null, null, null, null, false);
            alongside.accept(made.order());
            return made;
        });
        send(placed.outgoing());
        return placed.order();
    }

    public record CopyRequest(Long userId, FeeRates fees, Side side, OrderType orderType, TimeInForce timeInForce,
                              Long price, long quantity) {
    }

    public record CopiesPlaced(List<OrderDetail> placed, Set<Long> shortOfFunds, Set<Long> invalid) {
    }

    /**
     * Many copies of one lead order in one transaction: one user once per call, on a market and at fees the caller
     * has read. A copy never rests, so the open-order limits are not counted. {@code alongside} runs in the
     * transaction, before anything is sent: it must not open one or send.
     */
    public CopiesPlaced placeCopyOrders(SpotSymbol market, List<CopyRequest> requests,
                                        Consumer<List<OrderDetail>> alongside) {
        List<SpotCommandOutbox> queued = new ArrayList<>(requests.size());
        CopiesPlaced copies = transaction.execute(status -> {
            if (!market.acceptsNewOrders()) {
                throw new SymbolNotTradingException();
            }
            commandPartitions.requireExists(market);
            requireEngine(market);

            Set<Long> invalid = new HashSet<>();
            Map<UUID, CopyRequest> byOrderId = new LinkedHashMap<>();
            Map<Long, List<BalanceService.LockRequest>> locks = new LinkedHashMap<>();
            for (CopyRequest request : requests) {
                if (!isValidCopy(market, request)) {
                    invalid.add(request.userId());
                    continue;
                }
                UUID orderId = Ulid.randomUuid();
                byOrderId.put(orderId, request);
                boolean isBuy = request.side() == Side.BUY;
                locks.computeIfAbsent(isBuy ? market.getQuoteAssetId() : market.getBaseAssetId(),
                        assetId -> new ArrayList<>()).add(new BalanceService.LockRequest(request.userId(),
                        isBuy ? market.notionalOf(request.price(), request.quantity()) : request.quantity(),
                        orderId.toString(), "order-lock:" + orderId));
            }
            Set<Long> shortOfFunds = new HashSet<>();
            locks.forEach((assetId, wanted) ->
                    shortOfFunds.addAll(balanceService.lockAll(assetId, ReferenceType.ORDER, wanted)));

            List<SpotOrder> orders = new ArrayList<>(byOrderId.size());
            List<CommandOutboxService.NewOrderCommand> commands = new ArrayList<>(byOrderId.size());
            byOrderId.forEach((orderId, request) -> {
                if (shortOfFunds.contains(request.userId())) {
                    return;
                }
                TimeInForce timeInForce = request.orderType() == OrderType.MARKET
                        ? TimeInForce.IOC : request.timeInForce();
                orders.add(new SpotOrder(orderId, request.userId(), market.getId(), request.side(),
                        request.orderType(), timeInForce, request.price(), null, request.quantity(), null,
                        request.fees().makerBps(), request.fees().takerBps(), null, null));
                commands.add(new CommandOutboxService.NewOrderCommand(orderId, request.userId(),
                        placeCommand(orderId, market.getSymbol(), request.userId(), request.side(),
                                request.orderType(), timeInForce, request.price(), null, request.quantity(), null,
                                request.fees(), null, null, null)));
            });
            List<OrderDetail> placed = spotOrders.saveAll(orders).stream()
                    .map(order -> new OrderDetail(order, market.getSymbol())).toList();
            queued.addAll(outbox.enqueueNewOrders(market, commands));
            alongside.accept(placed);
            return new CopiesPlaced(placed, shortOfFunds, invalid);
        });
        queued.forEach(outbox::handOff);
        return copies;
    }

    private static boolean isValidCopy(SpotSymbol market, CopyRequest request) {
        if (request.orderType() == OrderType.MARKET) {
            return request.side() == Side.SELL && market.isMarketOrdersEnabled()
                    && market.isValidQuantity(true, request.quantity());
        }
        return request.orderType() == OrderType.LIMIT && request.timeInForce() != null
                && request.price() != null && market.isPriceOnTick(request.price())
                && market.isValidQuantity(false, request.quantity())
                && market.meetsNotional(request.price(), request.quantity());
    }

    private Placed placeInTransaction(Long userId, Long masterId, String symbol, Side side, OrderType orderType,
                                      TimeInForce requestedTimeInForce, String priceDecimal,
                                      String stopPriceDecimal, String quantityDecimal,
                                      String quoteOrderQtyDecimal, String clientOrderId,
                                      com.exchange.contracts.spot.v1.SelfTradePreventionMode
                                              selfTradePreventionMode,
                                      Integer trailingDeltaBps, boolean hooked) {
        if (clientOrderId != null) {
            var existing = spotOrders.findByUserIdAndClientOrderId(userId, clientOrderId);
            if (existing.isPresent()) {
                String placedOn = spotSymbols.findById(existing.get().getSymbolId())
                        .map(SpotSymbol::getSymbol).orElse(null);
                return new Placed(new OrderDetail(existing.get(), placedOn), Outgoing.NOTHING);
            }
        }

        SpotSymbol spotSymbol = spotSymbols.findBySymbol(symbol)
                .orElseThrow(() -> new SymbolNotFoundException(symbol));
        if (!spotSymbol.acceptsNewOrders()) {
            throw new SymbolNotTradingException();
        }
        // Before anything locks: an order that can never be published must not hold funds.
        commandPartitions.requireExists(spotSymbol);
        requireEngine(spotSymbol);

        boolean isConditional = orderType.isConditional();
        boolean isMarketFiring = MARKET_FIRING_TYPES.contains(orderType);
        boolean isBuy = side == Side.BUY;

        if (orderType == OrderType.MARKET && !spotSymbol.isMarketOrdersEnabled()) {
            throw new MarketOrdersDisabledException();
        }
        if (isConditional && !spotSymbol.isStopOrdersEnabled()) {
            throw new StopOrdersDisabledException();
        }
        if (requestedTimeInForce == TimeInForce.GTD) {
            throw new TimeInForceNotSupportedException("Unsupported time in force");
        }
        if (orderType != OrderType.MARKET && requestedTimeInForce == null) {
            throw new TimeInForceNotSupportedException("time in force is required");
        }
        if (requestedTimeInForce == TimeInForce.FOK && selfTradePreventionMode
                == com.exchange.contracts.spot.v1.SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_BOTH) {
            throw new FokWithExpireBothNotSupportedException();
        }
        TimeInForce timeInForce = orderType == OrderType.MARKET
                ? TimeInForce.IOC : requestedTimeInForce;

        if (trailingDeltaBps != null && (!isConditional
                || trailingDeltaBps < MIN_TRAILING_DELTA_BPS
                || trailingDeltaBps > MAX_TRAILING_DELTA_BPS)) {
            throw new InvalidTrailingDeltaException();
        }
        boolean isTrailing = trailingDeltaBps != null;

        Long price = null;
        if (LIMIT_PRICED_TYPES.contains(orderType)) {
            if (priceDecimal == null) {
                throw new InvalidPriceException("price is required for this order type");
            }
            price = parseMoney(priceDecimal,
                    () -> new InvalidPriceException("price must be a valid decimal"));
            if (!spotSymbol.isPriceOnTick(price)) {
                throw new InvalidPriceException("price is not on the symbol's tick size");
            }
        }

        Long stopPrice = null;
        if (isConditional) {
            if (stopPriceDecimal != null) {
                stopPrice = parseMoney(stopPriceDecimal,
                        () -> new InvalidStopPriceException("stopPrice must be a valid decimal"));
                if (!spotSymbol.isPriceOnTick(stopPrice)) {
                    throw new InvalidStopPriceException(
                            "stopPrice is not on the symbol's tick size");
                }
            } else if (!isTrailing) {
                throw new InvalidStopPriceException(
                        "stopPrice is required unless trailingDeltaBps is set");
            }
        }

        long quantity = 0;
        Long quoteOrderQty = null;
        if (isMarketFiring) {
            if (isBuy) {
                if (quoteOrderQtyDecimal == null) {
                    throw new QuoteOrderQtyRequiredException();
                }
                if (quantityDecimal != null) {
                    throw new QuoteOrderQtyNotSupportedException();
                }
                quoteOrderQty = parseMoney(quoteOrderQtyDecimal, () -> new InvalidQuantityException(
                        "quoteOrderQty must be a valid decimal"));
                if (!spotSymbol.isValidQuoteQuantity(quoteOrderQty)) {
                    throw new InvalidQuantityException("quoteOrderQty is out of range");
                }
            } else {
                if (quoteOrderQtyDecimal != null) {
                    throw new QuoteOrderQtyNotSupportedException();
                }
                if (quantityDecimal == null) {
                    throw new InvalidQuantityException("quantity is required");
                }
                quantity = parseMoney(quantityDecimal,
                        () -> new InvalidQuantityException("quantity must be a valid decimal"));
                if (!spotSymbol.isValidQuantity(true, quantity)) {
                    throw new InvalidQuantityException(
                            "quantity is out of range or off the step size");
                }
            }
        } else {
            if (quoteOrderQtyDecimal != null) {
                throw new QuoteOrderQtyNotSupportedException();
            }
            if (quantityDecimal == null) {
                throw new InvalidQuantityException("quantity is required");
            }
            quantity = parseMoney(quantityDecimal,
                    () -> new InvalidQuantityException("quantity must be a valid decimal"));
            if (!spotSymbol.isValidQuantity(false, quantity)) {
                throw new InvalidQuantityException(
                        "quantity is out of range or off the step size");
            }
            if (!spotSymbol.meetsNotional(price, quantity)) {
                throw new NotionalOutOfRangeException();
            }
        }

        checkOrderLimits(userId, spotSymbol, isConditional);

        FeeRates feeRates = resolveFees(userId, masterId);
        UUID orderId = Ulid.randomUuid();

        Long lockAssetId = isBuy ? spotSymbol.getQuoteAssetId() : spotSymbol.getBaseAssetId();
        long lockAmount = isBuy
                ? (quoteOrderQty != null ? quoteOrderQty : spotSymbol.notionalOf(price, quantity))
                : quantity;
        if (hooked && masterId != null && subAccountHook.isPresent()) {
            subAccountHook.get().beforeLock(orderId, userId, spotSymbol, side, lockAmount, quantity);
        }
        balanceService.lock(userId, lockAssetId, lockAmount, ReferenceType.ORDER,
                orderId.toString(), "order-lock:" + orderId);

        SpotOrder order = new SpotOrder(orderId, userId, spotSymbol.getId(), side, orderType,
                timeInForce, price, stopPrice, quantity, quoteOrderQty,
                feeRates.makerBps(), feeRates.takerBps(), clientOrderId, trailingDeltaBps);
        if (isConditional) {
            order.setStatus(OrderStatus.PENDING_TRIGGER);
        }
        spotOrders.save(order);

        // With the row and the lock: a command for a rolled-back order trades on funds nobody holds.
        return new Placed(new OrderDetail(order, spotSymbol.getSymbol()),
                Outgoing.queued(outbox.enqueue(spotSymbol, orderId, userId,
                        placeCommand(orderId, spotSymbol.getSymbol(), userId, side, orderType,
                                timeInForce, price, stopPrice, quantity, quoteOrderQty, feeRates,
                                trailingDeltaBps, clientOrderId, selfTradePreventionMode))));
    }

    /** Never load and save the row here: it would race {@link SpotOrderRepository#applyFillAtomically}. */
    public void cancelOrder(Long userId, UUID orderId) {
        send(transaction.execute(status -> cancelInTransaction(userId, orderId)));
    }

    private Outgoing cancelInTransaction(Long userId, UUID orderId) {
        // The ownership check cannot be skipped: the engine cancels by order id alone and never compares user_id.
        SpotOrder order = spotOrders.findById(orderId)
                .filter(o -> o.getUserId().equals(userId))
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        if (order.getStatus().isTerminal()) {
            throw new OrderNotCancelableException(order.getStatus());
        }

        SpotSymbol spotSymbol = spotSymbols.findById(order.getSymbolId())
                .orElseThrow(() -> new SymbolNotFoundException(String.valueOf(order.getSymbolId())));

        com.exchange.contracts.spot.v1.Command command =
                cancelCommand(orderId, spotSymbol.getSymbol(), userId, order.getClientOrderId());
        return outbox.hasPendingFor(orderId)
                ? Outgoing.queued(outbox.enqueue(spotSymbol, orderId, userId, command))
                : Outgoing.direct(spotSymbol, command);
    }

    private void requireEngine(SpotSymbol spotSymbol) {
        if (!enginePresence.isLive(spotSymbol.getCommandPartition())) {
            throw new EngineUnavailableException();
        }
    }

    /** Any extra lock is taken here, sized for the worst fill, before the engine sees the amend; only settlement releases (docs/reference/locked-funds.md). */
    public void amendOrder(Long userId, UUID orderId, String priceDecimal, String stopPriceDecimal,
                           String quantityDecimal, String quoteOrderQtyDecimal) {
        send(transaction.execute(status -> amendInTransaction(userId, orderId, priceDecimal,
                stopPriceDecimal, quantityDecimal, quoteOrderQtyDecimal)));
    }

    private Outgoing amendInTransaction(Long userId, UUID orderId, String priceDecimal,
                                        String stopPriceDecimal, String quantityDecimal,
                                        String quoteOrderQtyDecimal) {
        // Same reason as cancelOrder: the engine trusts the user_id it is sent.
        SpotOrder order = spotOrders.findById(orderId)
                .filter(o -> o.getUserId().equals(userId))
                .orElseThrow(() -> new OrderNotFoundException(orderId));
        if (!OrderStatus.CANCELABLE.contains(order.getStatus())) {
            throw new OrderNotAmendableException("order is " + order.getStatus());
        }
        boolean parked = order.getStatus() == OrderStatus.PENDING_TRIGGER;
        if (!parked && (order.getOrderType() == OrderType.MARKET
                || order.getTimeInForce() != TimeInForce.GTC)) {
            throw new OrderNotAmendableException("only a resting GTC order or a parked one can be amended");
        }
        SpotSymbol spotSymbol = spotSymbols.findById(order.getSymbolId())
                .orElseThrow(() -> new SymbolNotFoundException(String.valueOf(order.getSymbolId())));
        // An amend can cross the book and trade, so a closed market refuses it; only a cancel is never refused.
        if (!spotSymbol.acceptsNewOrders()) {
            throw new SymbolNotTradingException();
        }
        requireEngine(spotSymbol);

        boolean quoteSized = order.getQuoteOrderQty() != null;
        if (order.getTrailingDeltaBps() != null && (priceDecimal != null || stopPriceDecimal != null)) {
            throw new FieldNotAmendableException(priceDecimal != null ? "price" : "stopPrice",
                    "a trailing order takes a new size only");
        }
        if (stopPriceDecimal != null && !parked) {
            throw new FieldNotAmendableException("stopPrice", "the order has already triggered");
        }
        if (priceDecimal != null && order.getPrice() == null) {
            throw new FieldNotAmendableException("price", "the order fires at the market price");
        }
        if (quantityDecimal != null && quoteSized) {
            throw new FieldNotAmendableException("quantity", "the order is sized by quoteOrderQty");
        }
        if (quoteOrderQtyDecimal != null && !quoteSized) {
            throw new FieldNotAmendableException("quoteOrderQty", "the order is sized by quantity");
        }

        Long newPrice = changed(priceDecimal, order.getPrice(),
                () -> new InvalidPriceException("price must be a valid decimal"));
        Long newStopPrice = changed(stopPriceDecimal, order.getStopPrice(),
                () -> new InvalidStopPriceException("stopPrice must be a valid decimal"));
        Long newQuantity = changed(quantityDecimal, order.getQuantity(),
                () -> new InvalidQuantityException("quantity must be a valid decimal"));
        Long newQuoteQty = changed(quoteOrderQtyDecimal, order.getQuoteOrderQty(),
                () -> new InvalidQuantityException("quoteOrderQty must be a valid decimal"));
        if (newPrice == null && newStopPrice == null && newQuantity == null && newQuoteQty == null) {
            throw new NothingToAmendException();
        }

        if (newPrice != null && !spotSymbol.isPriceOnTick(newPrice)) {
            throw new InvalidPriceException("price is not on the symbol's tick size");
        }
        if (newStopPrice != null && !spotSymbol.isPriceOnTick(newStopPrice)) {
            throw new InvalidStopPriceException("stopPrice is not on the symbol's tick size");
        }
        if (newQuoteQty != null && (!spotSymbol.isValidQuoteQuantity(newQuoteQty)
                || newQuoteQty <= order.getCumulativeQuoteQuantity())) {
            throw new InvalidQuantityException("quoteOrderQty is out of range");
        }
        boolean marketFiring = order.getPrice() == null;
        if (newQuantity != null && (!spotSymbol.isValidQuantity(marketFiring, newQuantity)
                || newQuantity <= order.getFilledQuantity())) {
            throw new InvalidQuantityException(
                    "quantity is out of range, off the step size, or not above what has filled");
        }
        Long price = newPrice != null ? newPrice : order.getPrice();
        long quantity = newQuantity != null ? newQuantity : order.getQuantity();
        if (price != null && !spotSymbol.meetsNotional(price, quantity)) {
            throw new NotionalOutOfRangeException();
        }

        if (spotOrders.claimAmend(orderId, OrderStatus.CANCELABLE) == 0) {
            throw order.isAmendPending() || spotOrders.isAmendPending(orderId)
                    ? new AmendPendingException()
                    : new OrderNotAmendableException("order is no longer open");
        }

        long oldTotal = quoteSized ? order.getQuoteOrderQty() : order.getQuantity();
        long newTotal = quoteSized ? (newQuoteQty != null ? newQuoteQty : oldTotal) : quantity;
        long filled = quoteSized ? order.getCumulativeQuoteQuantity() : order.getFilledQuantity();
        long additional = OrderLock.additionalFor(spotSymbol, order, price, oldTotal, newTotal, filled);
        UUID commandId = Ulid.randomUuid();
        if (additional > 0) {
            balanceService.lock(userId, OrderLock.assetId(spotSymbol, order), additional,
                    ReferenceType.ORDER, orderId.toString(), "order-amend-lock:" + commandId);
        }

        com.exchange.contracts.spot.v1.AmendOrder.Builder amend =
                com.exchange.contracts.spot.v1.AmendOrder.newBuilder()
                        .setOrderId(ByteString.copyFrom(Ulid.toBytes(orderId)))
                        .setUserId(userId)
                        .setAdditionalLocked(additional);
        if (order.getClientOrderId() != null) {
            amend.setClientOrderId(order.getClientOrderId());
        }
        if (newPrice != null) {
            amend.setNewPrice(newPrice);
        }
        if (newStopPrice != null) {
            amend.setNewStopPrice(newStopPrice);
        }
        if (newQuantity != null) {
            amend.setNewQuantity(newQuantity);
        }
        if (newQuoteQty != null) {
            amend.setNewQuoteOrderQty(newQuoteQty);
        }
        // With the claim and the extra lock: otherwise settlement could release a lock never taken.
        return Outgoing.queued(outbox.enqueue(spotSymbol, orderId, userId,
                com.exchange.contracts.spot.v1.Command.newBuilder()
                        .setCommandId(ByteString.copyFrom(Ulid.toBytes(commandId)))
                        .setSymbol(spotSymbol.getSymbol())
                        .setTimestampUs(Instant.now().toEpochMilli() * 1_000)
                        .setAmendOrder(amend)
                        .build()));
    }

    public void amendOrderByClientId(Long userId, String clientOrderId, String priceDecimal,
                                     String stopPriceDecimal, String quantityDecimal,
                                     String quoteOrderQtyDecimal) {
        send(transaction.execute(status -> amendInTransaction(userId, idOf(userId, clientOrderId),
                priceDecimal, stopPriceDecimal, quantityDecimal, quoteOrderQtyDecimal)));
    }

    private UUID idOf(Long userId, String clientOrderId) {
        return spotOrders.findByUserIdAndClientOrderId(userId, clientOrderId)
                .orElseThrow(() -> new OrderNotFoundException(clientOrderId)).getId();
    }

    private Long changed(String decimal, Long current, Supplier<RuntimeException> onInvalid) {
        if (decimal == null) {
            return null;
        }
        long value = parseMoney(decimal, onInvalid);
        return current != null && current == value ? null : value;
    }

    public void cancelOrderByClientId(Long userId, String clientOrderId) {
        send(transaction.execute(status -> cancelInTransaction(userId, idOf(userId, clientOrderId))));
    }

    public int cancelAllOrders(Long userId, String symbol, Side side, OrderType type,
                               OpenOrderScope scope) {
        CancelledAll cancelled = transaction.execute(status ->
                cancelAllInTransaction(userId, symbol, side, type, scope));
        cancelled.outgoing().forEach(this::send);
        return cancelled.count();
    }

    private CancelledAll cancelAllInTransaction(Long userId, String symbol, Side side, OrderType type,
                                                OpenOrderScope scope) {
        Long symbolId = null;
        if (symbol != null && !symbol.isBlank()) {
            symbolId = spotSymbols.findBySymbol(symbol).map(SpotSymbol::getId).orElse(null);
            if (symbolId == null) {
                return new CancelledAll(0, List.of());
            }
        }
        Long onlySymbol = symbolId;
        List<SpotOrder> matching = spotOrders.findByUserIdAndStatusIn(userId, OrderStatus.CANCELABLE)
                .stream()
                .filter(o -> onlySymbol == null || o.getSymbolId().equals(onlySymbol))
                .filter(o -> side == null || o.getSide() == side)
                .filter(o -> type == null || o.getOrderType() == type)
                .filter(o -> scope == OpenOrderScope.ALL
                        || (scope == OpenOrderScope.TRIGGERS) == (o.getStatus() == OrderStatus.PENDING_TRIGGER))
                .toList();
        if (matching.isEmpty()) {
            return new CancelledAll(0, List.of());
        }
        Set<Long> symbolIds = matching.stream().map(SpotOrder::getSymbolId).collect(Collectors.toSet());
        Map<Long, SpotSymbol> symbols = spotSymbols.findAllById(symbolIds).stream()
                .collect(Collectors.toMap(SpotSymbol::getId, Function.identity()));

        boolean queue = outbox.hasPendingForUser(userId);
        List<Outgoing> outgoing = new ArrayList<>();
        for (SpotSymbol market : symbols.values()) {
            com.exchange.contracts.spot.v1.Command command =
                    cancelAllCommand(market.getSymbol(), userId, side, type, scope);
            outgoing.add(queue ? Outgoing.queued(outbox.enqueue(market, null, userId, command))
                    : Outgoing.direct(market, command));
        }
        return new CancelledAll(matching.size(), outgoing);
    }

    private static com.exchange.contracts.spot.v1.Command cancelAllCommand(
            String symbolCode, Long userId, Side side, OrderType type, OpenOrderScope scope) {
        com.exchange.contracts.spot.v1.CancelAllOrders.Builder cancelAll =
                com.exchange.contracts.spot.v1.CancelAllOrders.newBuilder().setUserId(userId);
        if (side != null) {
            cancelAll.setSide(toProtoSide(side));
        }
        if (type != null) {
            cancelAll.setOrderType(toProtoOrderType(type));
        }
        if (scope != OpenOrderScope.ALL) {
            cancelAll.setScope(scope == OpenOrderScope.BOOK
                    ? CancelScope.CANCEL_SCOPE_BOOK
                    : CancelScope.CANCEL_SCOPE_TRIGGERS);
        }
        return com.exchange.contracts.spot.v1.Command.newBuilder()
                .setCommandId(ByteString.copyFrom(Ulid.toBytes(Ulid.randomUuid())))
                .setSymbol(symbolCode)
                .setTimestampUs(Instant.now().toEpochMilli() * 1_000)
                .setCancelAllOrders(cancelAll)
                .build();
    }

    private void publishDirect(SpotSymbol market, com.exchange.contracts.spot.v1.Command command) {
        try {
            kafka.send(Topics.SPOT_COMMANDS, market.getCommandPartition(), market.getSymbol(),
                            command.toByteArray())
                    .get(KAFKA_PUBLISH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted publishing to " + market.getSymbol(), e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("failed to publish to " + market.getSymbol(), e);
        }
    }

    private static com.exchange.contracts.spot.v1.Command cancelCommand(UUID orderId, String symbolCode,
                                                                        Long userId, String clientOrderId) {
        com.exchange.contracts.spot.v1.CancelOrder.Builder cancelOrder =
                com.exchange.contracts.spot.v1.CancelOrder.newBuilder()
                        .setOrderId(ByteString.copyFrom(Ulid.toBytes(orderId)))
                        .setUserId(userId);
        if (clientOrderId != null) {
            cancelOrder.setClientOrderId(clientOrderId);
        }
        return com.exchange.contracts.spot.v1.Command.newBuilder()
                .setCommandId(ByteString.copyFrom(Ulid.toBytes(Ulid.randomUuid())))
                .setSymbol(symbolCode)
                .setTimestampUs(Instant.now().toEpochMilli() * 1_000)
                .setCancelOrder(cancelOrder)
                .build();
    }

    private long parseMoney(String decimal, Supplier<RuntimeException> onInvalid) {
        try {
            return Money.toWire(decimal);
        } catch (IllegalArgumentException e) {
            throw onInvalid.get();
        }
    }

    private void checkOrderLimits(Long userId, SpotSymbol symbol, boolean isConditional) {
        Instant now = Instant.now();

        var symbolOverride = symbolUserLimitOverrides
                .findByUserIdAndSymbolId(userId, symbol.getId())
                .filter(o -> o.isEffective(now));
        int symbolCap = symbolOverride.map(SpotSymbolUserOrderLimitOverride::getMaxOpenOrders)
                .filter(Objects::nonNull)
                .orElse(symbol.getMaxOpenOrders());
        long symbolOpen = spotOrders.countByUserIdAndSymbolIdAndStatusIn(
                userId, symbol.getId(), OrderStatus.OPEN);
        if (symbolOpen >= symbolCap) {
            throw new OrderLimitExceededException();
        }

        SpotExchangeOrderLimits defaults = exchangeLimits
                .findById(SpotExchangeOrderLimits.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException(
                        "spot_exchange_order_limits singleton row is missing"));
        var accountOverride = userLimitOverrides.findByUserId(userId).filter(o -> o.isEffective(now));
        int accountCap = accountOverride.map(SpotUserOrderLimitOverride::getMaxNumOrders)
                .filter(Objects::nonNull)
                .orElse(defaults.getMaxNumOrders());
        long accountOpen = spotOrders.countByUserIdAndStatusIn(userId, OrderStatus.OPEN);
        if (accountOpen >= accountCap) {
            throw new OrderLimitExceededException();
        }

        if (!isConditional) {
            return;
        }

        int symbolAlgoCap = symbolOverride
                .map(SpotSymbolUserOrderLimitOverride::getMaxOpenConditionalOrders)
                .filter(Objects::nonNull)
                .orElse(symbol.getMaxOpenConditionalOrders());
        long symbolAlgoOpen = spotOrders.countByUserIdAndSymbolIdAndOrderTypeInAndStatusIn(
                userId, symbol.getId(), OrderType.CONDITIONAL, OrderStatus.OPEN);
        if (symbolAlgoOpen >= symbolAlgoCap) {
            throw new AlgoOrderLimitExceededException();
        }

        int accountAlgoCap = accountOverride.map(SpotUserOrderLimitOverride::getMaxNumAlgoOrders)
                .filter(Objects::nonNull)
                .orElse(defaults.getMaxNumAlgoOrders());
        long accountAlgoOpen = spotOrders.countByUserIdAndOrderTypeInAndStatusIn(
                userId, OrderType.CONDITIONAL, OrderStatus.OPEN);
        if (accountAlgoOpen >= accountAlgoCap) {
            throw new AlgoOrderLimitExceededException();
        }
    }

    private FeeRates resolveFees(Long userId, Long masterId) {
        return feeQuery.ratesFor(userId, masterId, FeeProduct.SPOT);
    }

    private static com.exchange.contracts.spot.v1.Command placeCommand(
            UUID orderId, String symbolCode, Long userId, Side side,
            OrderType orderType, TimeInForce timeInForce, Long price, Long stopPrice,
            long quantity, Long quoteOrderQty, FeeRates feeRates,
            Integer trailingDeltaBps, String clientOrderId,
            com.exchange.contracts.spot.v1.SelfTradePreventionMode selfTradePreventionMode) {
        com.exchange.contracts.spot.v1.PlaceOrder.Builder placeOrder =
                com.exchange.contracts.spot.v1.PlaceOrder.newBuilder()
                        .setOrderId(ByteString.copyFrom(Ulid.toBytes(orderId)))
                        .setUserId(userId)
                        .setSide(toProtoSide(side))
                        .setOrderType(toProtoOrderType(orderType))
                        .setQuantity(quantity)
                        .setMakerFeeBps(feeRates.makerBps())
                        .setTakerFeeBps(feeRates.takerBps())
                        .setSelfTradePreventionMode(selfTradePreventionMode == null
                                || selfTradePreventionMode == com.exchange.contracts.spot.v1
                                        .SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_UNSPECIFIED
                                ? com.exchange.contracts.spot.v1.SelfTradePreventionMode
                                        .SELF_TRADE_PREVENTION_MODE_EXPIRE_MAKER
                                : selfTradePreventionMode);
        if (orderType != OrderType.MARKET) {
            placeOrder.setTimeInForce(toProtoTimeInForce(timeInForce));
        }
        if (price != null) {
            placeOrder.setPrice(price);
        }
        if (stopPrice != null) {
            placeOrder.setStopPrice(stopPrice);
        }
        if (quoteOrderQty != null) {
            placeOrder.setQuoteOrderQty(quoteOrderQty);
        }
        if (clientOrderId != null) {
            placeOrder.setClientOrderId(clientOrderId);
        }
        if (trailingDeltaBps != null) {
            placeOrder.setTrailingDeltaBps(trailingDeltaBps);
        }

        return com.exchange.contracts.spot.v1.Command.newBuilder()
                .setCommandId(ByteString.copyFrom(Ulid.toBytes(Ulid.randomUuid())))
                .setSymbol(symbolCode)
                .setTimestampUs(Instant.now().toEpochMilli() * 1_000)
                .setPlaceOrder(placeOrder)
                .build();
    }

    private static com.exchange.contracts.spot.v1.Side toProtoSide(Side side) {
        return side == Side.BUY
                ? com.exchange.contracts.spot.v1.Side.SIDE_BUY
                : com.exchange.contracts.spot.v1.Side.SIDE_SELL;
    }

    private static com.exchange.contracts.spot.v1.OrderType toProtoOrderType(OrderType type) {
        return switch (type) {
            case LIMIT -> com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_LIMIT;
            case MARKET -> com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_MARKET;
            case STOP_LOSS -> com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_STOP_LOSS;
            case STOP_LOSS_LIMIT ->
                    com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_STOP_LOSS_LIMIT;
            case TAKE_PROFIT -> com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_TAKE_PROFIT;
            case TAKE_PROFIT_LIMIT ->
                    com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_TAKE_PROFIT_LIMIT;
            case LIMIT_MAKER -> com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_LIMIT_MAKER;
        };
    }

    private static com.exchange.contracts.spot.v1.TimeInForce toProtoTimeInForce(TimeInForce tif) {
        return switch (tif) {
            case GTC -> com.exchange.contracts.spot.v1.TimeInForce.TIME_IN_FORCE_GTC;
            case IOC -> com.exchange.contracts.spot.v1.TimeInForce.TIME_IN_FORCE_IOC;
            case FOK -> com.exchange.contracts.spot.v1.TimeInForce.TIME_IN_FORCE_FOK;
            case GTD -> throw new IllegalStateException("GTD is rejected before this is reached");
        };
    }
}
