package com.exchange.bff.mfa.dto;

import com.exchange.user.mfa.dto.TotpEnrolment;

public record TotpEnrolmentView(String secret, String provisioningUri) {

    public static TotpEnrolmentView of(TotpEnrolment enrolment) {
        return new TotpEnrolmentView(enrolment.secret(), enrolment.provisioningUri());
    }
}
