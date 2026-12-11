package com.exchange.bff.auth;

import com.exchange.common.crypto.Sha256;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class LoginChallengeStore {

    private static final Duration TTL = Duration.ofMinutes(5);

    private static final int MAX_ATTEMPTS = 5;

    private static final String KEY = "login-challenge:";
    private static final String ATTEMPTS_KEY = "login-challenge-attempts:";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;

    public LoginChallengeStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public String issue(Long userId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set(key(token), String.valueOf(userId), TTL);
        return token;
    }

    public Optional<Long> resolve(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String userId = redis.opsForValue().get(key(token));
        return Optional.ofNullable(userId).map(Long::valueOf);
    }

    public void invalidate(String token) {
        redis.delete(key(token));
        redis.delete(attemptsKey(token));
    }

    public void registerFailure(String token) {
        Long attempts = redis.opsForValue().increment(attemptsKey(token));
        redis.expire(attemptsKey(token), TTL);
        if (attempts != null && attempts >= MAX_ATTEMPTS) {
            invalidate(token);
        }
    }

    private static String key(String token) {
        return KEY + hash(token);
    }

    private static String attemptsKey(String token) {
        return ATTEMPTS_KEY + hash(token);
    }

    private static String hash(String token) {
        return HexFormat.of().formatHex(Sha256.of(token));
    }
}
