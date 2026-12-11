package com.exchange.bff.order;

import com.exchange.bff.common.security.TradingAccount;
import com.exchange.bff.common.security.RequiresTrading;
import com.exchange.bff.order.dto.AmendOrderRequest;
import com.exchange.bff.order.dto.AmendOrderResponse;
import com.exchange.bff.order.dto.CancelAllResponse;
import com.exchange.bff.order.dto.CancelOrderResponse;
import com.exchange.bff.order.dto.PlaceOrderRequest;
import com.exchange.bff.order.dto.PlaceOrderResponse;
import com.exchange.spot.history.TimeRange;
import com.exchange.spot.order.OrderQueryService;
import com.exchange.spot.order.OrderRequestFields;
import com.exchange.spot.order.OpenOrderScope;
import com.exchange.spot.order.OrderService;
import com.exchange.spot.order.OrderTimeField;
import com.exchange.spot.order.OrderType;
import com.exchange.spot.order.Side;
import com.exchange.spot.order.dto.OrderDetail;
import com.exchange.spot.order.dto.OrderView;
import com.exchange.user.identity.User;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Scoped to {@code @TradingAccount}: no path takes a user id from the request. */
@RestController
@RequestMapping("/bff/orders")
public class OrderController {

    private static final int MAX_PAGE_SIZE = 200;
    private static final int DEFAULT_PAGE_SIZE = 50;

    private final OrderService orderService;
    private final OrderQueryService orderQueryService;

    public OrderController(OrderService orderService, OrderQueryService orderQueryService) {
        this.orderService = orderService;
        this.orderQueryService = orderQueryService;
    }

    @PostMapping
    @RequiresTrading
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PlaceOrderResponse place(@Valid @RequestBody PlaceOrderRequest request,
                                    @TradingAccount User user) {
        OrderDetail placed = orderService.placeOrder(user.getId(), user.getParentUserId(), request.symbol(),
                OrderRequestFields.side(request.side()),
                OrderRequestFields.orderType(request.orderType()),
                OrderRequestFields.timeInForce(request.timeInForce()), request.price(),
                request.stopPrice(), request.quantity(), request.quoteOrderQty(),
                request.clientOrderId(),
                OrderRequestFields.selfTradePreventionMode(request.selfTradePreventionMode()),
                request.trailingDeltaBps());
        return new PlaceOrderResponse(placed.order().getId().toString());
    }

    @GetMapping
    public List<OrderView> open(@TradingAccount User user) {
        return orderQueryService.openOrders(user.getId()).stream().map(OrderView::of).toList();
    }

    @GetMapping("/history")
    public List<OrderView> history(@TradingAccount User user,
                                   @RequestParam(required = false) String symbol,
                                   @RequestParam(required = false) Side side,
                                   @RequestParam(required = false) Instant from,
                                   @RequestParam(required = false) Instant to,
                                   @RequestParam(defaultValue = "CREATED_AT") OrderTimeField timeField,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        TimeRange range = TimeRange.of(from, to, Instant.now());
        return orderQueryService.history(user.getId(), symbol, side, range, timeField,
                        Math.max(page, 0), clamp(size)).stream()
                .map(OrderView::of)
                .toList();
    }

    @GetMapping("/{orderId}")
    public OrderView byId(@TradingAccount User user, @PathVariable UUID orderId) {
        return OrderView.of(orderQueryService.byId(user.getId(), orderId));
    }

    /** Gated like placing, unlike cancel: an amend can add exposure. */
    @PatchMapping("/{orderId}")
    @RequiresTrading
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AmendOrderResponse amend(@TradingAccount User user, @PathVariable UUID orderId,
                                    @RequestBody AmendOrderRequest request) {
        orderService.amendOrder(user.getId(), orderId, request.price(), request.stopPrice(),
                request.quantity(), request.quoteOrderQty());
        return AmendOrderResponse.amending(orderId.toString());
    }

    @DeleteMapping("/{orderId}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CancelOrderResponse cancel(@TradingAccount User user, @PathVariable UUID orderId) {
        orderService.cancelOrder(user.getId(), orderId);
        return new CancelOrderResponse(orderId.toString());
    }

    /** Ungated like a single cancel: a lapsed account must get out. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CancelAllResponse cancelAll(@TradingAccount User user,
                                       @RequestParam(required = false) String symbol,
                                       @RequestParam(required = false) Side side,
                                       @RequestParam(required = false) OrderType type,
                                       @RequestParam(defaultValue = "ALL") OpenOrderScope scope) {
        return new CancelAllResponse(
                orderService.cancelAllOrders(user.getId(), symbol, side, type, scope));
    }

    private static int clamp(int size) {
        if (size <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }
}
