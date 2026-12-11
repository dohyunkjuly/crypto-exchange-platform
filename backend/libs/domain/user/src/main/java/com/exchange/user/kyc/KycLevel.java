package com.exchange.user.kyc;

/** Declaration order is the rank: {@link #atLeast} compares by it, so reordering silently changes who may trade. */
public enum KycLevel {
    NONE,
    BASIC,
    INTERMEDIATE,
    ADVANCED;

    public boolean atLeast(KycLevel required) {
        return compareTo(required) >= 0;
    }
}
