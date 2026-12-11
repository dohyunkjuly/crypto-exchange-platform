package com.exchange.admin.bff.copy.dto;

import com.exchange.copy.leader.LeaderStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CopyLeaderViews {

    private CopyLeaderViews() {
    }

    public record Row(UUID id, Long userId, String email, String displayName, String bio, LeaderStatus status,
                      long followers, Long leadUserId, Instant appliedAt, Instant reviewedAt, String reviewReason,
                      Integer profitShareBps) {
    }

    public record ProfitShare(@Min(0) @Max(10_000) Integer profitShareBps) {
    }

    public record Page_(List<Row> items, long total, int page, int size) {
    }

    public record Reason(@NotBlank @Size(max = 255) String reason) {
    }
}
