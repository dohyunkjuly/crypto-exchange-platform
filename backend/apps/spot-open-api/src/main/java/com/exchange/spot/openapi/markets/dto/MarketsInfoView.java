package com.exchange.spot.openapi.markets.dto;

import java.util.List;

public record MarketsInfoView(List<SymbolView> symbols, List<RateLimitView> rateLimits) {
    public record RateLimitView(String type, String window, int limit) {
    }
}
