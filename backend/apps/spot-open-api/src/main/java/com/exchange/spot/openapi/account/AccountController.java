package com.exchange.spot.openapi.account;

import com.exchange.fee.FeeProduct;
import com.exchange.fee.FeeQueryService;
import com.exchange.spot.openapi.account.dto.AccountView;
import com.exchange.spot.openapi.account.dto.FeeRatesView;
import com.exchange.spot.openapi.common.ratelimit.OrderRateInterceptor;
import com.exchange.spot.openapi.common.ratelimit.RateLimitUsage;
import com.exchange.spot.openapi.common.ratelimit.Weight;
import com.exchange.spot.openapi.common.ratelimit.WeightInterceptor;
import com.exchange.spot.openapi.common.security.CurrentUser;
import com.exchange.user.apikey.UserApiKey;
import com.exchange.user.eligibility.EligibilityService;
import com.exchange.user.identity.User;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/account")
public class AccountController {

    private final EligibilityService eligibility;
    private final FeeQueryService fees;
    private final WeightInterceptor weight;
    private final OrderRateInterceptor orderRate;

    public AccountController(EligibilityService eligibility, FeeQueryService fees, WeightInterceptor weight,
                             OrderRateInterceptor orderRate) {
        this.eligibility = eligibility;
        this.fees = fees;
        this.weight = weight;
        this.orderRate = orderRate;
    }

    @GetMapping
    @Weight(10)
    public AccountView account(@CurrentUser User user, @CurrentUser UserApiKey key) {
        return AccountView.of(user, key, eligibility.canTrade(user),
                FeeRatesView.of(fees.summaryFor(user.getId(), user.getParentUserId(), FeeProduct.SPOT)));
    }

    @GetMapping("/rate-limits")
    public List<RateLimitUsage> rateLimits(@CurrentUser UserApiKey key, HttpServletRequest request) {
        List<RateLimitUsage> usage = new ArrayList<>();
        usage.add(weight.usage(request));
        usage.addAll(orderRate.usage(key.getApiKey()));
        return usage;
    }
}
