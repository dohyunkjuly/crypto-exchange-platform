package com.exchange.bff.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank @Size(min = 12) String newPassword,
        String currentPassword,
        String mfaCode) {
}
