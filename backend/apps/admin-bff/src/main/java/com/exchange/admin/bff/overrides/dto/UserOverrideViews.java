package com.exchange.admin.bff.overrides.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class UserOverrideViews {

    private UserOverrideViews() {
    }

    public record FeeGrant(int makerFeeBps, int takerFeeBps, String reason, Instant expiresAt, boolean effective,
                           String grantedBy, Instant updatedAt) {
    }

    public record LimitGrant(Integer maxOrders, Integer maxStops, String reason, Instant expiresAt, boolean effective,
                             String grantedBy, Instant updatedAt) {
    }

    public record FeeView(int makerFeeBps, int takerFeeBps, String source, Integer tierLevel, String tierName,
                          boolean subAccount, FeeGrant override) {
    }

    public record LimitView(String symbol, int defaultOrders, int defaultStops, LimitGrant own) {
    }

    public record Overrides(FeeView fee, LimitView orderLimit, List<LimitView> marketLimits) {
    }

    public record FeeBody(int makerFeeBps, int takerFeeBps, @NotBlank @Size(max = 255) String reason, Instant expiresAt) {
    }

    public record LimitBody(String symbol, Integer maxOrders, Integer maxStops, @NotBlank @Size(max = 255) String reason,
                            Instant expiresAt) {
    }
}
