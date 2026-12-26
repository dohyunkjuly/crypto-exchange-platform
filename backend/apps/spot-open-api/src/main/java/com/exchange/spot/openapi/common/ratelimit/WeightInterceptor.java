package com.exchange.spot.openapi.common.ratelimit;

import com.exchange.core.api.exception.ApiException;
import com.exchange.core.ratelimit.RateLimiter;
import com.exchange.core.ratelimit.RateLimiter.Usage;
import com.exchange.spot.openapi.common.errors.OpenApiErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class WeightInterceptor implements HandlerInterceptor {

    public static final String USED_HEADER = "X-USED-WEIGHT-1M";
    static final Duration WINDOW = Duration.ofMinutes(1);

    private final RateLimiter limiter;
    private final int maxWeight;

    public WeightInterceptor(RateLimiter limiter,
                             @Value("${exchange.rate-limit.request-weight-per-minute}") int maxWeight) {
        this.limiter = limiter;
        this.maxWeight = maxWeight;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        int weight = weightOf(request, handler);
        Usage usage = limiter.charge(keyOf(request), weight, WINDOW);
        response.setHeader(USED_HEADER, String.valueOf(usage.used()));
        if (usage.used() > maxWeight) {
            response.setHeader("Retry-After", String.valueOf(Math.max(1, usage.secondsUntilReset())));
            throw new ApiException(OpenApiErrorCode.RATE_LIMIT_EXCEEDED);
        }
        return true;
    }

    public RateLimitUsage usage(HttpServletRequest request) {
        return RateLimitUsage.of("REQUEST_WEIGHT", "1m", maxWeight, limiter.peek(keyOf(request)));
    }

    private static String keyOf(HttpServletRequest request) {
        return "ratelimit:oapi:weight:" + request.getRemoteAddr();
    }

    static int weightOf(HttpServletRequest request, Object handler) {
        Weight w = handler instanceof HandlerMethod m ? m.getMethodAnnotation(Weight.class) : null;
        if (w == null) {
            return 1;
        }
        if (w.perLimit() <= 0) {
            return w.value();
        }
        int limit;
        try {
            limit = Integer.parseInt(request.getParameter("limit"));
        } catch (NumberFormatException e) {
            return w.value();
        }
        return Math.max(w.value(), (int) Math.ceil(limit / (double) w.perLimit()));
    }
}
