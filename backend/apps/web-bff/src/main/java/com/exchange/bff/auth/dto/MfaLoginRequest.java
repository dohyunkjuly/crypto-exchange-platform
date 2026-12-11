package com.exchange.bff.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record MfaLoginRequest(@NotBlank String challengeToken, @NotBlank String code) {
}
