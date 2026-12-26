package com.exchange.spot.openapi.common.ratelimit;

import com.exchange.core.ratelimit.RateLimiter.Usage;

public record RateLimitUsage(String type, String window, int limit, long used, long resetSeconds) {

    static RateLimitUsage of(String type, String window, int limit, Usage usage) {
        return new RateLimitUsage(type, window, limit, usage.used(), usage.secondsUntilReset());
    }
}
