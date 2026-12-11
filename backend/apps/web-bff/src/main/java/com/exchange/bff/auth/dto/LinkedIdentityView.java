package com.exchange.bff.auth.dto;

import com.exchange.user.identity.external.UserExternalIdentity;
import java.time.Instant;

public record LinkedIdentityView(String provider, String email, Instant linkedAt,
                                 Instant lastLoginAt) {

    public static LinkedIdentityView of(UserExternalIdentity identity) {
        return new LinkedIdentityView(identity.getProvider().name(), identity.getEmail(),
                identity.getLinkedAt(), identity.getLastLoginAt());
    }
}
