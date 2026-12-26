package com.exchange.admin.bff.common.errors;

import com.exchange.core.api.error.HttpErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Never renumbered (docs/reference/error-codes.md). */
@Getter
public enum AdminErrorCode implements HttpErrorCode {
    INVALID_CREDENTIALS(10401, HttpStatus.UNAUTHORIZED, "Invalid email or password"),
    TOO_MANY_ATTEMPTS(10402, HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later."),
    NOT_AUTHENTICATED(10403, HttpStatus.UNAUTHORIZED, "No valid session -- log in and try again"),
    INVALID_TOTP_CODE(10404, HttpStatus.UNAUTHORIZED, "Invalid or expired code"),
    TOTP_ALREADY_ENROLLED(10405, HttpStatus.CONFLICT, "An authenticator is already enrolled"),
    TOTP_NOT_ENROLLED(10406, HttpStatus.BAD_REQUEST, "No authenticator is enrolled yet"),
    ROLE_REQUIRED(10407, HttpStatus.FORBIDDEN, "Your role does not allow this"),
    STEP_UP_REQUIRED(10408, HttpStatus.FORBIDDEN, "This action needs a fresh authenticator code"),
    ADMIN_NOT_FOUND(10409, HttpStatus.NOT_FOUND, "No such admin"),
    EMAIL_ALREADY_REGISTERED(10410, HttpStatus.CONFLICT, "An admin with that email exists"),
    CANNOT_ACT_ON_SELF(10411, HttpStatus.CONFLICT, "You cannot do that to your own account"),
    WEAK_PASSWORD(10412, HttpStatus.BAD_REQUEST, "The password must be at least 12 characters"),
    USER_NOT_FOUND(10501, HttpStatus.NOT_FOUND, "No such customer"),
    ALREADY_IN_THAT_STATE(10502, HttpStatus.CONFLICT, "The account is already in that state"),
    API_KEY_NOT_FOUND(10503, HttpStatus.NOT_FOUND, "No such API key"),
    INVALID_KYC_LEVEL(10504, HttpStatus.BAD_REQUEST, "Approve to a level; NONE is what a rejection sets"),
    INSUFFICIENT_BALANCE(12001, HttpStatus.CONFLICT, "The account holds less than that"),
    ASSET_NOT_FOUND(12002, HttpStatus.NOT_FOUND, "No such asset"),
    INVALID_AMOUNT(12003, HttpStatus.BAD_REQUEST, "The amount must be positive, to at most 8 decimal places"),
    INVALID_RECIPIENT(12004, HttpStatus.BAD_REQUEST, "Payouts go to a customer's main account"),
    FEE_OVERRIDE_ON_SUB_ACCOUNT(13001, HttpStatus.CONFLICT, "A sub-account pays its master's fee override: set it on the master"),
    INVALID_OVERRIDE(13002, HttpStatus.BAD_REQUEST, "The override is not valid"),
    OVERRIDE_NOT_FOUND(13003, HttpStatus.NOT_FOUND, "There is no such override to remove"),
    INVALID_FEE_LEVEL(13004, HttpStatus.BAD_REQUEST, "The fee level is not valid"),
    FEE_LEVEL_NOT_FOUND(13005, HttpStatus.NOT_FOUND, "No such fee level"),
    MARKET_NOT_FOUND(20001, HttpStatus.NOT_FOUND, "No such market"),
    ORDER_NOT_FOUND(20601, HttpStatus.NOT_FOUND, "No such order"),
    INVALID_ORDER_STATE(20603, HttpStatus.BAD_REQUEST, "State is open, closed, or an order status"),
    INVALID_MARKET(20701, HttpStatus.BAD_REQUEST, "The market's settings are not valid"),
    MARKET_ALREADY_LISTED(20702, HttpStatus.CONFLICT, "That pair is already listed"),
    COPY_LEADER_NOT_FOUND(40001, HttpStatus.NOT_FOUND, "No such leader"),
    COPY_LEADER_WRONG_STATE(40014, HttpStatus.CONFLICT, "That cannot be done to a leader in this state"),
    INVALID_COPY_SETTINGS(40015, HttpStatus.BAD_REQUEST, "The copy settings are not valid");

    private final int code;
    private final HttpStatus status;
    private final String message;

    AdminErrorCode(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }
}
