package com.exchange.bff.kyc;

import com.exchange.bff.common.security.CurrentUser;
import com.exchange.bff.kyc.dto.KycDetailsView;
import com.exchange.bff.kyc.dto.KycStatusView;
import com.exchange.bff.kyc.dto.SubmitKycRequest;
import com.exchange.user.identity.User;
import com.exchange.user.kyc.KycService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/kyc")
public class KycController {

    private final KycService kyc;

    public KycController(KycService kyc) {
        this.kyc = kyc;
    }

    @GetMapping
    public KycStatusView status(@CurrentUser User user) {
        return KycStatusView.of(kyc.statusOf(user.getId()));
    }

    @GetMapping("/details")
    public ResponseEntity<KycDetailsView> details(@CurrentUser User user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(KycDetailsView.of(kyc.statusOf(user.getId())));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public KycStatusView submit(@Valid @RequestBody SubmitKycRequest request,
                                @CurrentUser User user, HttpServletRequest http) {
        kyc.submit(user.getId(), request.legalFirstName(), request.legalLastName(),
                request.dateOfBirth(), request.nationality(), request.residenceCountry(),
                clientIp(http));
        return KycStatusView.of(kyc.statusOf(user.getId()));
    }

    private String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
