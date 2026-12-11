package com.exchange.spot.openapi.common.security;

import com.exchange.user.apikey.UserApiKey;
import com.exchange.user.identity.User;

public record SignedRequest(UserApiKey key, User user) {
    static final String ATTRIBUTE = "signedRequest";
}
