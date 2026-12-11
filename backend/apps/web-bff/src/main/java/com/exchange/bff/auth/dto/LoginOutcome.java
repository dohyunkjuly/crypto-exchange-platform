package com.exchange.bff.auth.dto;

public record LoginOutcome(LoginResult session, String challengeToken) {

    public static LoginOutcome authenticated(LoginResult session) {
        return new LoginOutcome(session, null);
    }

    public static LoginOutcome mfaRequired(String challengeToken) {
        return new LoginOutcome(null, challengeToken);
    }

    public boolean isMfaRequired() {
        return challengeToken != null;
    }
}
