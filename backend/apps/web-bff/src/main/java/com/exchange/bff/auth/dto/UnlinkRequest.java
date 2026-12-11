package com.exchange.bff.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record UnlinkRequest(@NotBlank String password) {
}
