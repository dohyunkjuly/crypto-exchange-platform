package com.exchange.bff.auth.dto;

import com.exchange.user.identity.User;
import java.time.Instant;

public record LoginResult(User user, String sessionToken, Instant expiresAt) {
}
