package com.exchange.bff.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoginView(boolean mfaRequired, String challengeToken, UserView user) {

    public static LoginView signedIn(UserView user) {
        return new LoginView(false, null, user);
    }

    public static LoginView challenge(String challengeToken) {
        return new LoginView(true, challengeToken, null);
    }
}
