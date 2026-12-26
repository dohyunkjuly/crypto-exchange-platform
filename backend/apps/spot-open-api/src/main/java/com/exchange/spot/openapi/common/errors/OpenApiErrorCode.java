package com.exchange.spot.openapi.common.errors;

import com.exchange.core.api.error.HttpErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum OpenApiErrorCode implements HttpErrorCode {

    RATE_LIMIT_EXCEEDED(10003, HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),
    UNKNOWN_API_KEY(10101, HttpStatus.UNAUTHORIZED, "Unknown API key"),
    INVALID_SIGNATURE(10102, HttpStatus.UNAUTHORIZED, "Bad signature"),
    TIMESTAMP_OUT_OF_WINDOW(10103, HttpStatus.UNAUTHORIZED,
            "Timestamp is outside the receive window"),
    IP_NOT_ALLOWED(10104, HttpStatus.FORBIDDEN, "This IP is not on the key's allowlist"),
    PERMISSION_DENIED(10105, HttpStatus.FORBIDDEN, "The key lacks the permission for this request"),
    API_KEY_INACTIVE(10106, HttpStatus.UNAUTHORIZED, "API key revoked or expired"),
    KYC_REQUIRED(10201, HttpStatus.FORBIDDEN, "Identity verification is required to trade"),
    MFA_REQUIRED(10202, HttpStatus.FORBIDDEN, "A second factor must be active on the account"),
    EMAIL_NOT_VERIFIED(10203, HttpStatus.FORBIDDEN, "The account's email is not verified"),
    ACCOUNT_FROZEN(10204, HttpStatus.FORBIDDEN, "The account is frozen"),
    /** Deliberately says no more: the customer is never told the account was suspended, or why. */
    TRADING_NOT_AVAILABLE(10205, HttpStatus.FORBIDDEN, "Trading is not available on this account"),
    NOT_A_MASTER_ACCOUNT(11001, HttpStatus.FORBIDDEN, "Only a master account's key may manage sub-accounts"),
    SUB_ACCOUNT_LIMIT_REACHED(11002, HttpStatus.CONFLICT, "No more sub-accounts can be created"),
    SUB_ACCOUNT_NOT_FOUND(11003, HttpStatus.NOT_FOUND, "No such sub-account"),
    SUB_ACCOUNT_FROZEN(11004, HttpStatus.FORBIDDEN, "That sub-account is frozen"),
    INSUFFICIENT_BALANCE(12001, HttpStatus.BAD_REQUEST, "Insufficient balance"),
    ASSET_NOT_FOUND(12002, HttpStatus.NOT_FOUND, "No such asset"),
    SYMBOL_NOT_FOUND(20001, HttpStatus.NOT_FOUND, "No such symbol"),
    SYMBOL_NOT_TRADING(20002, HttpStatus.BAD_REQUEST, "Symbol is not open for trading"),
    MARKET_ORDERS_DISABLED(20003, HttpStatus.BAD_REQUEST, "Market orders are disabled for this symbol"),
    STOP_ORDERS_DISABLED(20004, HttpStatus.BAD_REQUEST, "Stop/take-profit orders are disabled for this symbol"),
    TIME_IN_FORCE_NOT_SUPPORTED(20005, HttpStatus.BAD_REQUEST, "This time in force is not supported for this order"),
    INVALID_PRICE(20006, HttpStatus.BAD_REQUEST, "Price is required and must be on the tick size"),
    INVALID_STOP_PRICE(20007, HttpStatus.BAD_REQUEST, "Stop price is required (unless trailing) and must be on the tick size"),
    INVALID_QUANTITY(20008, HttpStatus.BAD_REQUEST, "Quantity is out of range or off the step size"),
    QUOTE_ORDER_QTY_REQUIRED(20009, HttpStatus.BAD_REQUEST, "A market-firing BUY requires quoteOrderQty"),
    QUOTE_ORDER_QTY_NOT_SUPPORTED(20010, HttpStatus.BAD_REQUEST, "quoteOrderQty is not valid for this order"),
    INVALID_TRAILING_DELTA(20011, HttpStatus.BAD_REQUEST, "trailingDeltaBps must be between 10 and 2000, and only on a conditional order"),
    NOTIONAL_OUT_OF_RANGE(20012, HttpStatus.BAD_REQUEST, "Order notional is out of the symbol's allowed range"),
    ORDER_LIMIT_EXCEEDED(20013, HttpStatus.BAD_REQUEST, "Too many open orders"),
    ALGO_ORDER_LIMIT_EXCEEDED(20014, HttpStatus.BAD_REQUEST, "Too many open conditional orders"),
    MARKET_UNAVAILABLE(20015, HttpStatus.SERVICE_UNAVAILABLE, "This market is not available right now"),
    FOK_EXPIRE_BOTH_NOT_SUPPORTED(20016, HttpStatus.BAD_REQUEST, "EXPIRE_BOTH cannot be combined with FOK"),
    INVALID_SIDE(20017, HttpStatus.BAD_REQUEST, "side must be BUY or SELL"),
    INVALID_ORDER_TYPE(20018, HttpStatus.BAD_REQUEST, "Unknown order type"),
    INVALID_TIME_IN_FORCE(20019, HttpStatus.BAD_REQUEST, "Unknown time in force"),
    INVALID_SELF_TRADE_PREVENTION_MODE(20020, HttpStatus.BAD_REQUEST, "selfTradePreventionMode must be EXPIRE_TAKER, EXPIRE_MAKER or EXPIRE_BOTH"),
    COPY_ACCOUNT_NOT_TRADABLE(20021, HttpStatus.FORBIDDEN, "A copy account is traded by copying, not by hand"),
    MARKET_NOT_ALLOWED(20022, HttpStatus.BAD_REQUEST, "This account cannot trade this market"),
    MARKET_PAUSED(20023, HttpStatus.SERVICE_UNAVAILABLE, "Trading on this market is paused"),
    ORDER_NOT_CANCELABLE(20401, HttpStatus.CONFLICT, "Order is no longer open and cannot be canceled"),
    ORDER_NOT_AMENDABLE(20501, HttpStatus.CONFLICT, "This order can no longer be amended"),
    AMEND_PENDING(20502, HttpStatus.CONFLICT, "An amend of this order is still being processed"),
    NOTHING_TO_AMEND(20503, HttpStatus.BAD_REQUEST, "The amend changes nothing"),
    FIELD_NOT_AMENDABLE(20504, HttpStatus.BAD_REQUEST, "That field cannot be amended on this order"),
    ORDER_NOT_FOUND(20601, HttpStatus.NOT_FOUND, "No such order"),
    INVALID_TIME_RANGE(20602, HttpStatus.BAD_REQUEST, "The time range must run forwards and span at most 90 days"),
    INVALID_CANDLE_INTERVAL(30001, HttpStatus.BAD_REQUEST, "Unknown candle interval"),
    NO_MARKET_DATA(30002, HttpStatus.NOT_FOUND, "No market data for this symbol yet"),
    INVALID_DEPTH_GROUPING(30003, HttpStatus.BAD_REQUEST, "Unsupported price grouping");

    private final int code;
    private final HttpStatus status;
    private final String message;

    OpenApiErrorCode(int code, HttpStatus status, String message) {
        this.code = code;
        this.status = status;
        this.message = message;
    }
}
