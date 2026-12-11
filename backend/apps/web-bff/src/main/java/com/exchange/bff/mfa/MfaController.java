package com.exchange.bff.mfa;

import com.exchange.bff.common.security.CurrentUser;
import com.exchange.bff.mfa.dto.MfaCodeRequest;
import com.exchange.bff.mfa.dto.MfaStatusView;
import com.exchange.bff.mfa.dto.RecoveryCodesView;
import com.exchange.bff.mfa.dto.TotpEnrolmentView;
import com.exchange.user.identity.User;
import com.exchange.user.mfa.MfaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/mfa")
public class MfaController {

    private final MfaService mfa;

    private final String issuer;

    public MfaController(MfaService mfa,
                         @Value("${EXCHANGE_NAME}") String exchangeName) {
        this.mfa = mfa;
        this.issuer = exchangeName.trim();
    }

    @GetMapping
    public MfaStatusView status(@CurrentUser User user) {
        return new MfaStatusView(mfa.isEnabled(user.getId()),
                mfa.remainingRecoveryCodes(user.getId()), mfa.enabledAt(user.getId()).orElse(null));
    }

    @PostMapping("/totp")
    public TotpEnrolmentView startEnrolment(@CurrentUser User user) {
        return TotpEnrolmentView.of(
                mfa.startTotpEnrolment(user.getId(), user.getEmail(), issuer));
    }

    @PostMapping("/totp/confirm")
    public RecoveryCodesView confirmEnrolment(@Valid @RequestBody MfaCodeRequest request,
                                              @CurrentUser User user,
                                              HttpServletRequest http) {
        return new RecoveryCodesView(
                mfa.confirmTotpEnrolment(user.getId(), request.code(), clientIp(http)));
    }

    @PostMapping("/recovery-codes")
    public RecoveryCodesView regenerateRecoveryCodes(@Valid @RequestBody MfaCodeRequest request,
                                                    @CurrentUser User user,
                                                    HttpServletRequest http) {
        return new RecoveryCodesView(
                mfa.regenerateRecoveryCodes(user.getId(), request.code(), clientIp(http)));
    }

    @PostMapping("/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@Valid @RequestBody MfaCodeRequest request, @CurrentUser User user,
                        HttpServletRequest http) {
        mfa.disable(user.getId(), request.code(), clientIp(http));
    }

    private String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
