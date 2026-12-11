package com.exchange.admin.bff.ledger.dto;

import java.time.Instant;

public final class LedgerViews {

    private LedgerViews() {
    }

    public record Row(String id, Long userId, String userEmail, String asset, int displayDecimals, String type,
                      String amount, String balanceAfter, String referenceType, String referenceId, Instant createdAt) {
    }
}
