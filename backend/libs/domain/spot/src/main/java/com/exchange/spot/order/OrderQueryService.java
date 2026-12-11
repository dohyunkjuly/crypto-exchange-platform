package com.exchange.spot.order;

import com.exchange.spot.history.TimeRange;
import com.exchange.spot.order.dto.OrderDetail;
import com.exchange.spot.order.exception.OrderExceptions.OrderNotFoundException;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderQueryService {

    private final SpotOrderRepository spotOrders;
    private final SpotSymbolRepository spotSymbols;

    public OrderQueryService(SpotOrderRepository spotOrders, SpotSymbolRepository spotSymbols) {
        this.spotOrders = spotOrders;
        this.spotSymbols = spotSymbols;
    }

    public List<OrderDetail> openOrders(Long userId) {
        return withSymbols(spotOrders.findByUserIdAndStatusIn(userId, OrderStatus.OPEN).stream()
                .sorted(Comparator.comparing(SpotOrder::getCreatedAt).reversed())
                .toList());
    }

    public List<OrderDetail> history(Long userId, String symbol, Side side, TimeRange range,
                                     OrderTimeField timeField, int page, int size) {
        Long symbolId = null;
        if (symbol != null && !symbol.isBlank()) {
            symbolId = spotSymbols.findBySymbol(symbol).map(SpotSymbol::getId).orElse(null);
            if (symbolId == null) {
                return List.of();
            }
        }
        PageRequest request = PageRequest.of(page, size);
        return withSymbols(timeField == OrderTimeField.UPDATED_AT
                ? spotOrders.findHistoryByUpdatedAt(userId, symbolId, side, range.from(), range.to(), request)
                : spotOrders.findHistoryByCreatedAt(userId, symbolId, side, range.from(), range.to(), request));
    }

    public OrderDetail byId(Long userId, UUID orderId) {
        SpotOrder order = spotOrders.findById(orderId)
                .filter(o -> o.getUserId().equals(userId))
                .orElseThrow(() -> new OrderNotFoundException(orderId));
        return new OrderDetail(order, symbolCode(order.getSymbolId()));
    }

    private List<OrderDetail> withSymbols(List<SpotOrder> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        Set<Long> symbolIds = new HashSet<>();
        for (SpotOrder order : orders) {
            symbolIds.add(order.getSymbolId());
        }
        Map<Long, String> codes = codesById(symbolIds);
        return orders.stream()
                .map(order -> new OrderDetail(order, codes.get(order.getSymbolId())))
                .toList();
    }

    private Map<Long, String> codesById(Collection<Long> symbolIds) {
        return spotSymbols.findAllById(symbolIds).stream()
                .collect(Collectors.toMap(SpotSymbol::getId, SpotSymbol::getSymbol));
    }

    private String symbolCode(Long symbolId) {
        return spotSymbols.findById(symbolId).map(SpotSymbol::getSymbol).orElse(null);
    }
}
