package com.exchange.bff.mfa.dto;

import java.time.Instant;

public record MfaStatusView(boolean enabled, long recoveryCodesRemaining, Instant enabledAt) {
}
