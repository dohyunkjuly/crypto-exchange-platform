package com.exchange.bff.apikey.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public record CreateApiKeyRequest(
        @NotBlank @Size(max = 64) String label,
        boolean canRead,
        boolean canTrade,
        boolean canWithdraw,
        List<String> ipAllowlist,
        Instant expiresAt,
        @NotBlank String mfaCode) {
}
