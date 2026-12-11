package com.exchange.bff.kyc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

public record SubmitKycRequest(
        @NotBlank String legalFirstName,
        @NotBlank String legalLastName,
        @NotNull @Past LocalDate dateOfBirth,
        @Pattern(regexp = "[A-Z]{2}") String nationality,
        @Pattern(regexp = "[A-Z]{2}") String residenceCountry) {
}
