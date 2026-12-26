package com.exchange.core.ratelimit;

import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RateLimiter {

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public boolean allow(String key, int weight, int maxWeight, Duration window) {
        return charge(key, weight, window).used() <= maxWeight;
    }

    public record Usage(long used, long secondsUntilReset) {
    }

    public Usage peek(String key) {
        String total = redis.opsForValue().get(key);
        Long ttl = redis.getExpire(key);
        return total == null ? new Usage(0, 0) : new Usage(Long.parseLong(total), ttl == null || ttl < 0 ? 0 : ttl);
    }

    public Usage charge(String key, int weight, Duration window) {
        Long total = redis.opsForValue().increment(key, weight);
        // total == weight means the key is new, whatever the weight, so the expiry is set once per window.
        if (total != null && total == weight) {
            redis.expire(key, window);
        }
        Long ttl = redis.getExpire(key);
        return new Usage(total == null ? 0 : total, ttl == null || ttl < 0 ? window.toSeconds() : ttl);
    }
}
