package com.exchange.bff.common.security;

import com.exchange.user.eligibility.EligibilityService;
import com.exchange.user.identity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class TradingEligibilityInterceptor implements HandlerInterceptor {

    private final EligibilityService eligibility;

    public TradingEligibilityInterceptor(EligibilityService eligibility) {
        this.eligibility = eligibility;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        if (!(handler instanceof HandlerMethod method)
                || method.getMethodAnnotation(RequiresTrading.class) == null) {
            return true;
        }
        Object user = request.getAttribute(AuthenticationInterceptor.CURRENT_USER_ATTRIBUTE);
        if (!(user instanceof User currentUser)) {
            throw new IllegalStateException("@RequiresTrading on a handler that is not "
                    + "behind AuthenticationInterceptor: " + method);
        }
        eligibility.requireCanTrade(currentUser);
        return true;
    }
}
