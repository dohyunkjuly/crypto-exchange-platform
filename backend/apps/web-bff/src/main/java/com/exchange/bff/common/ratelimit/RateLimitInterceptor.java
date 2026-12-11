package com.exchange.bff.common.ratelimit;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.core.api.exception.ApiException;
import com.exchange.core.ratelimit.RateLimiter;
import org.springframework.beans.factory.annotation.Value;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.cors.CorsUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimiter rateLimiter;
    private final int maxRequests;
    private final Duration window;

    public RateLimitInterceptor(RateLimiter rateLimiter,
                                @Value("${exchange.rate-limit.max-requests:100}") int maxRequests,
                                @Value("${exchange.rate-limit.window-seconds:60}")
                                long windowSeconds) {
        this.rateLimiter = rateLimiter;
        this.maxRequests = maxRequests;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        if (CorsUtils.isPreFlightRequest(request)) {
            return true;
        }

        String key = "ratelimit:bff:" + request.getRemoteAddr();
        if (!rateLimiter.allow(key, 1, maxRequests, window)) {
            throw new ApiException(BffHttpErrorCode.RATE_LIMIT_EXCEEDED);
        }
        return true;
    }
}
