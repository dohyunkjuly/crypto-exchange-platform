package com.exchange.bff.common.security;

import com.exchange.bff.auth.AuthService;
import com.exchange.bff.auth.SessionCredentials;
import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.core.api.exception.ApiException;
import com.exchange.user.identity.User;
import org.springframework.web.cors.CorsUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AuthenticationInterceptor implements HandlerInterceptor {

    static final String CURRENT_USER_ATTRIBUTE = "currentUser";

    private final AuthService authService;

    public AuthenticationInterceptor(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        if (CorsUtils.isPreFlightRequest(request)) {
            return true;
        }

        String rawToken = SessionCredentials.read(request);
        User user = rawToken == null ? null : authService.validateSession(rawToken).orElse(null);
        if (user == null) {
            throw new ApiException(BffHttpErrorCode.NOT_AUTHENTICATED);
        }
        request.setAttribute(CURRENT_USER_ATTRIBUTE, user);
        return true;
    }
}
