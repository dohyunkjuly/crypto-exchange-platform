package com.exchange.bff.auth;

import com.exchange.bff.auth.dto.ChangePasswordRequest;
import com.exchange.bff.auth.dto.GoogleSignInRequest;
import com.exchange.bff.auth.dto.LinkedIdentityView;
import com.exchange.bff.auth.dto.LoginOutcome;
import com.exchange.bff.auth.dto.LoginRequest;
import com.exchange.bff.auth.dto.LoginView;
import com.exchange.bff.auth.dto.PasswordResetConfirmRequest;
import com.exchange.bff.auth.dto.PasswordResetRequest;
import com.exchange.bff.auth.dto.MfaLoginRequest;
import com.exchange.bff.auth.dto.LoginResult;
import com.exchange.bff.auth.dto.RegisterRequest;
import com.exchange.bff.auth.dto.VerifyEmailRequest;
import com.exchange.bff.auth.dto.UnlinkRequest;
import com.exchange.bff.auth.dto.UserView;
import com.exchange.bff.common.security.CurrentUser;
import com.exchange.user.identity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/auth")
public class AuthController {

    private final AuthService authService;
    private final EmailVerificationService emailVerification;
    private final GoogleAuthService googleAuth;
    private final PasswordResetService passwordReset;
    private final PasswordChangeService passwordChange;

    public AuthController(AuthService authService, EmailVerificationService emailVerification, GoogleAuthService googleAuth, PasswordResetService passwordReset, PasswordChangeService passwordChange) {
        this.authService = authService;
        this.emailVerification = emailVerification;
        this.googleAuth = googleAuth;
        this.passwordReset = passwordReset;
        this.passwordChange = passwordChange;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserView register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        User user = authService.register(request.email(), request.password(), request.name(),
                clientIp(http));
        return UserView.of(user);
    }

    @PostMapping("/login")
    public LoginView login(@Valid @RequestBody LoginRequest request, HttpServletRequest http,
                           HttpServletResponse response) {
        LoginOutcome outcome = authService.login(request.email(), request.password(),
                clientIp(http), http.getHeader(HttpHeaders.USER_AGENT));
        if (outcome.isMfaRequired()) {
            return LoginView.challenge(outcome.challengeToken());
        }
        return LoginView.signedIn(setSession(outcome.session(), http, response));
    }

    @PostMapping("/google")
    public LoginView google(@Valid @RequestBody GoogleSignInRequest request,
                            HttpServletRequest http, HttpServletResponse response) {
        LoginOutcome outcome = googleAuth.signIn(request.idToken(), clientIp(http),
                http.getHeader(HttpHeaders.USER_AGENT));
        if (outcome.isMfaRequired()) {
            return LoginView.challenge(outcome.challengeToken());
        }
        return LoginView.signedIn(setSession(outcome.session(), http, response));
    }

    @GetMapping("/identities")
    public List<LinkedIdentityView> identities(@CurrentUser User user) {
        return googleAuth.linkedIdentities(user.getId()).stream()
                .map(LinkedIdentityView::of)
                .toList();
    }

    @PostMapping("/google/unlink")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlinkGoogle(@Valid @RequestBody UnlinkRequest request,
                             @CurrentUser User user, HttpServletRequest http) {
        googleAuth.unlinkGoogle(user, request.password(), clientIp(http));
    }

    @PostMapping("/login/mfa")
    public UserView loginMfa(@Valid @RequestBody MfaLoginRequest request,
                             HttpServletRequest http, HttpServletResponse response) {
        LoginResult result = authService.completeMfaLogin(request.challengeToken(),
                request.code(), clientIp(http), http.getHeader(HttpHeaders.USER_AGENT));
        return setSession(result, http, response);
    }

    private UserView setSession(LoginResult result, HttpServletRequest http,
                                HttpServletResponse response) {
        if (SessionCredentials.wantsBearer(http)) {
            response.setHeader(SessionCredentials.TOKEN_HEADER, result.sessionToken());
        } else {
            response.addHeader(HttpHeaders.SET_COOKIE,
                    SessionCookies.set(result.sessionToken(), result.expiresAt()).toString());
        }
        return UserView.of(result.user());
    }

    @DeleteMapping("/session")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest http, HttpServletResponse response) {
        String rawToken = SessionCredentials.read(http);
        if (rawToken != null) {
            authService.logout(rawToken, clientIp(http));
        }
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookies.clear().toString());
    }

    @DeleteMapping("/sessions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(@CurrentUser User user, HttpServletRequest http,
                          HttpServletResponse response) {
        authService.logoutAll(user.getId(), clientIp(http));
        response.addHeader(HttpHeaders.SET_COOKIE, SessionCookies.clear().toString());
    }

    @PostMapping("/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
                            @CurrentUser User user, HttpServletRequest http) {
        emailVerification.verify(user, request.code(), clientIp(http));
    }

    @PostMapping("/verify-email/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendVerification(@CurrentUser User user, HttpServletRequest http) {
        emailVerification.send(user, clientIp(http));
    }

    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void requestPasswordReset(@Valid @RequestBody PasswordResetRequest request,
                                     HttpServletRequest http) {
        passwordReset.request(request.email(), clientIp(http));
    }

    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request,
                                     HttpServletRequest http) {
        passwordReset.confirm(request.email(), request.code(), request.newPassword(),
                request.mfaCode(), clientIp(http));
    }

    @GetMapping("/me")
    public UserView me(@CurrentUser User user) {
        return UserView.of(user);
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest request, @CurrentUser User user,
                               HttpServletRequest http) {
        passwordChange.change(user, SessionCredentials.read(http), request.newPassword(), request.currentPassword(),
                request.mfaCode(), clientIp(http));
    }

    private String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
