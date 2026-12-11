package com.exchange.bff.auth.google;

public interface GoogleTokenVerifier {

    GoogleIdentity verify(String idToken);
}
