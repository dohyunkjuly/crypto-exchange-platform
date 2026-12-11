package com.exchange.bff.userws;

import com.exchange.bff.common.security.TradingAccounts;
import com.exchange.core.api.exception.ApiException;
import org.springframework.web.util.UriComponentsBuilder;
import com.exchange.bff.auth.AuthService;
import com.exchange.bff.auth.SessionCredentials;
import com.exchange.user.identity.User;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

/** {@code WebMvcConfig}'s interceptors never run for an upgrade, so the session check is repeated here. */
@Component
public class UserWsHandshakeInterceptor implements HandshakeInterceptor {

    static final String USER_ID_ATTRIBUTE = "userId";

    static final String SESSION_TOKEN_ATTRIBUTE = "sessionToken";

    private static final Logger log = LoggerFactory.getLogger(UserWsHandshakeInterceptor.class);

    private final AuthService authService;
    private final TradingAccounts accounts;

    public UserWsHandshakeInterceptor(AuthService authService, TradingAccounts accounts) {
        this.authService = authService;
        this.accounts = accounts;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler handler, Map<String, Object> attributes) {
        String rawToken = request instanceof ServletServerHttpRequest servlet
                ? SessionCredentials.read(servlet.getServletRequest()) : null;
        User user = rawToken == null ? null : authService.validateSession(rawToken).orElse(null);
        if (user == null) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        User account;
        try {
            account = accounts.resolve(user, UriComponentsBuilder.fromUri(request.getURI()).build()
                    .getQueryParams().getFirst(TradingAccounts.PARAMETER));
        } catch (ApiException e) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }
        attributes.put(USER_ID_ATTRIBUTE, account.getId());
        attributes.put(SESSION_TOKEN_ATTRIBUTE, rawToken);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception exception) {
        if (exception != null) {
            log.debug("user WebSocket handshake failed", exception);
        }
    }
}
