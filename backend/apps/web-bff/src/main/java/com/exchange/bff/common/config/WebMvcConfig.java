package com.exchange.bff.common.config;

import com.exchange.bff.common.security.AuthenticationInterceptor;
import com.exchange.bff.common.security.CurrentUserArgumentResolver;
import com.exchange.bff.common.security.TradingAccountArgumentResolver;
import com.exchange.bff.common.ratelimit.RateLimitInterceptor;
import com.exchange.bff.common.security.TradingEligibilityInterceptor;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final RateLimitInterceptor rateLimitInterceptor;
    private final AuthenticationInterceptor authenticationInterceptor;
    private final TradingEligibilityInterceptor tradingEligibilityInterceptor;
    private final CurrentUserArgumentResolver currentUserArgumentResolver;
    private final TradingAccountArgumentResolver tradingAccountArgumentResolver;

    public WebMvcConfig(RateLimitInterceptor rateLimitInterceptor,
                        AuthenticationInterceptor authenticationInterceptor,
                        TradingEligibilityInterceptor tradingEligibilityInterceptor,
                        CurrentUserArgumentResolver currentUserArgumentResolver,
                        TradingAccountArgumentResolver tradingAccountArgumentResolver) {
        this.rateLimitInterceptor = rateLimitInterceptor;
        this.authenticationInterceptor = authenticationInterceptor;
        this.tradingEligibilityInterceptor = tradingEligibilityInterceptor;
        this.currentUserArgumentResolver = currentUserArgumentResolver;
        this.tradingAccountArgumentResolver = tradingAccountArgumentResolver;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rateLimitInterceptor).addPathPatterns("/bff/**");

        registry.addInterceptor(authenticationInterceptor)
                .addPathPatterns("/bff/**")
                .excludePathPatterns("/bff/auth/register", "/bff/auth/login",
                        "/bff/auth/login/**", "/bff/auth/session", "/bff/auth/google",
                        "/bff/auth/password-reset", "/bff/auth/password-reset/**",
                        "/bff/market/**",
                        "/bff/symbols",
                        "/bff/copy/leaders", "/bff/copy/leaders/**");
        // Not excluded: /bff/auth/verify-email. The code is typed into a session, tying account to mailbox.

        registry.addInterceptor(tradingEligibilityInterceptor).addPathPatterns("/bff/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(currentUserArgumentResolver);
        resolvers.add(tradingAccountArgumentResolver);
    }
}
