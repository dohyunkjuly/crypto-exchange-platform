package com.exchange.admin.identity;

/** Declaration order is the rank: {@link #atLeast} compares by it. */
public enum AdminRole {
    VIEWER,
    OPERATOR,
    SUPERADMIN;

    public boolean atLeast(AdminRole needed) {
        return ordinal() >= needed.ordinal();
    }
}
