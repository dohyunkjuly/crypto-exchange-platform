package com.exchange.user.mfa.dto;

public record TotpEnrolment(String secret, String provisioningUri) {
}
