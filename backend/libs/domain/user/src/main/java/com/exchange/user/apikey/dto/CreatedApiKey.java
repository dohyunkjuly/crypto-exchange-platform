package com.exchange.user.apikey.dto;

import com.exchange.user.apikey.UserApiKey;

public record CreatedApiKey(UserApiKey key, String secret) {
}
