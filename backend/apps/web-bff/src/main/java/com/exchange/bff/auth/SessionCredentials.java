package com.exchange.bff.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/**
 * The app gets its token only by asking with {@link #DELIVERY_HEADER}: a browser's scripts must never read one.
 * An {@code Authorization} header is judged alone: no fallback to a cookie that happened to ride along.
 */
public final class SessionCredentials {

    public static final String DELIVERY_HEADER = "X-Session-Delivery";

    public static final String TOKEN_HEADER = "X-Session-Token";

    private static final String BEARER_DELIVERY = "bearer";
    private static final String BEARER_PREFIX = "Bearer ";

    private SessionCredentials() {
    }

    public static String read(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization != null) {
            if (!authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
                return null;
            }
            String token = authorization.substring(BEARER_PREFIX.length()).trim();
            return token.isEmpty() ? null : token;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (SessionCookies.COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public static boolean wantsBearer(HttpServletRequest request) {
        return BEARER_DELIVERY.equalsIgnoreCase(request.getHeader(DELIVERY_HEADER));
    }
}
