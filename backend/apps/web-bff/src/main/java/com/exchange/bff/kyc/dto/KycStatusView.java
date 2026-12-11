package com.exchange.bff.kyc.dto;

import com.exchange.user.kyc.UserKycProfile;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record KycStatusView(String status, String level, Instant submittedAt,
                            Instant reviewedAt, Instant expiresAt, String rejectionReason) {

    public static KycStatusView of(UserKycProfile profile) {
        return new KycStatusView(profile.getStatus().name(), profile.getLevel().name(),
                profile.getSubmittedAt(), profile.getReviewedAt(), profile.getExpiresAt(),
                profile.getRejectionReason());
    }
}
