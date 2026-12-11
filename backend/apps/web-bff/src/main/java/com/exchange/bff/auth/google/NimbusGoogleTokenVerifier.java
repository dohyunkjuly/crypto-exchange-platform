package com.exchange.bff.auth.google;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/** The audience check must not be dropped: without it any app's valid Google token signs in here. */
@Component
// Non-empty, not present: application.yml always maps it, and "" would make the audience check vacuous.
@ConditionalOnExpression("!'${exchange.google.client-id:}'.isEmpty()")
public class NimbusGoogleTokenVerifier implements GoogleTokenVerifier {

    /** Google mints tokens with either issuer spelling; accepting one rejects real tokens intermittently. */
    private static final List<String> ISSUERS =
            List.of("https://accounts.google.com", "accounts.google.com");

    private static final String JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";

    private final JwtDecoder decoder;

    public NimbusGoogleTokenVerifier(@Value("${exchange.google.client-id}") String clientId) {
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withJwkSetUri(JWK_SET_URI).build();
        nimbus.setJwtValidator(new DelegatingValidator(clientId));
        this.decoder = nimbus;
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (JwtException e) {
            throw new InvalidGoogleTokenException("Google token failed verification", e);
        }

        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new InvalidGoogleTokenException("Google token carries no subject");
        }
        return new GoogleIdentity(subject, jwt.getClaimAsString("email"),
                Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")));
    }

    private static final class DelegatingValidator implements OAuth2TokenValidator<Jwt> {

        private final OAuth2TokenValidator<Jwt> delegate;

        private DelegatingValidator(String clientId) {
            this.delegate = new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                    JwtValidators.createDefault(),
                    new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                            aud -> aud != null && aud.contains(clientId)),
                    new JwtClaimValidator<Object>(JwtClaimNames.ISS,
                            iss -> iss != null && ISSUERS.contains(iss.toString())));
        }

        @Override
        public org.springframework.security.oauth2.core.OAuth2TokenValidatorResult validate(
                Jwt token) {
            return delegate.validate(token);
        }
    }
}
