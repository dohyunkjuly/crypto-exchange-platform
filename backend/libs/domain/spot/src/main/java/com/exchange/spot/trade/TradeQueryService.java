package com.exchange.spot.trade;

import com.exchange.spot.history.TimeRange;
import com.exchange.spot.order.OrderType;
import com.exchange.spot.order.SpotOrder;
import com.exchange.spot.order.SpotOrderRepository;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.spot.trade.dto.UserTrade;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The projection drops the counterparty: never return SpotTrade. */
@Service
@Transactional(readOnly = true)
public class TradeQueryService {

    public static final int MAX_PAGE_SIZE = 500;

    private final SpotTradeRepository spotTrades;
    private final SpotSymbolRepository spotSymbols;
    private final AssetRepository assets;
    private final SpotOrderRepository spotOrders;

    public TradeQueryService(SpotTradeRepository spotTrades, SpotSymbolRepository spotSymbols,
                             AssetRepository assets, SpotOrderRepository spotOrders) {
        this.spotTrades = spotTrades;
        this.spotSymbols = spotSymbols;
        this.assets = assets;
        this.spotOrders = spotOrders;
    }

    public List<UserTrade> history(Long userId, String symbol, UserTrade.Side side,
                                   TimeRange range, int page, int size) {
        PageRequest request = PageRequest.of(Math.max(page, 0), clamp(size));
        Long symbolId = null;
        if (symbol != null && !symbol.isBlank()) {
            symbolId = spotSymbols.findBySymbol(symbol).map(SpotSymbol::getId).orElse(null);
            if (symbolId == null) {
                return List.of();
            }
        }
        return project(userId, spotTrades.findUserTrades(userId, symbolId,
                side != UserTrade.Side.SELL, side != UserTrade.Side.BUY,
                range.from(), range.to(), request));
    }

    private List<UserTrade> project(Long userId, List<SpotTrade> trades) {
        if (trades.isEmpty()) {
            return List.of();
        }
        Set<Long> symbolIds = trades.stream()
                .map(SpotTrade::getSymbolId).collect(Collectors.toCollection(HashSet::new));
        Map<Long, String> symbolNames = spotSymbols.findAllById(symbolIds).stream()
                .collect(Collectors.toMap(SpotSymbol::getId, SpotSymbol::getSymbol));

        Set<Long> feeAssetIds = new HashSet<>();
        for (SpotTrade trade : trades) {
            feeAssetIds.add(feeAssetIdFor(userId, trade));
        }
        feeAssetIds.remove(null);
        Map<Long, Asset> assetsById = assets.findAllById(feeAssetIds).stream()
                .collect(Collectors.toMap(Asset::getId, Function.identity()));

        Set<UUID> orderIds = trades.stream().map(trade -> ownOrderId(userId, trade))
                .collect(Collectors.toCollection(HashSet::new));
        Map<UUID, OrderType> orderTypes = spotOrders.findAllById(orderIds).stream()
                .collect(Collectors.toMap(SpotOrder::getId, SpotOrder::getOrderType));

        return trades.stream()
                .map(trade -> toUserTrade(userId, trade, symbolNames, assetsById, orderTypes))
                .toList();
    }

    private static UserTrade toUserTrade(Long userId, SpotTrade trade,
                                         Map<Long, String> symbolNames,
                                         Map<Long, Asset> assetsById,
                                         Map<UUID, OrderType> orderTypes) {
        boolean userBought = userId.equals(trade.getBuyerUserId());
        Long feeAssetId = feeAssetIdFor(userId, trade);
        Asset feeAsset = feeAssetId == null ? null : assetsById.get(feeAssetId);

        return new UserTrade(trade.getId(),
                symbolNames.get(trade.getSymbolId()),
                ownOrderId(userId, trade),
                orderTypes.get(ownOrderId(userId, trade)),
                trade.getPrice(),
                trade.getQuantity(),
                trade.getQuoteQuantity(),
                userBought ? UserTrade.Side.BUY : UserTrade.Side.SELL,
                userBought == trade.isBuyerIsMaker(),
                userBought ? trade.getBuyerFee() : trade.getSellerFee(),
                feeAsset == null ? null : feeAsset.getSymbol(),
                trade.getExecutedAt());
    }

    private static UUID ownOrderId(Long userId, SpotTrade trade) {
        return userId.equals(trade.getBuyerUserId()) ? trade.getBuyerOrderId() : trade.getSellerOrderId();
    }

    private static Long feeAssetIdFor(Long userId, SpotTrade trade) {
        return userId.equals(trade.getBuyerUserId())
                ? trade.getBuyerFeeAssetId()
                : trade.getSellerFeeAssetId();
    }

    private static int clamp(int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("size must be positive, was " + size);
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }
}
