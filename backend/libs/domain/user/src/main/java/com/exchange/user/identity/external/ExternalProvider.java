package com.exchange.user.identity.external;

/** Stored as a string with a CHECK (V1__user.sql), so adding one is a migration. Never rename or remove one. */
public enum ExternalProvider {
    GOOGLE,
    APPLE
}
