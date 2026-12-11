package com.exchange.wallet.withdrawal;

public enum WithdrawalStatus {
    REQUESTED,
    PENDING_APPROVAL,
    APPROVED,
    BROADCASTING,
    BROADCAST,
    CONFIRMED,
    REJECTED,
    CANCELLED,
    FAILED
}
