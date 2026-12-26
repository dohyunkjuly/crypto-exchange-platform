export const BffCode = {
  INVALID_CREDENTIALS: 10301,
  TOO_MANY_ATTEMPTS: 10302,
  EMAIL_ALREADY_REGISTERED: 10303,
  NOT_AUTHENTICATED: 10304,
  KYC_REQUIRED: 10201,
  MFA_REQUIRED: 10202,
  INVALID_MFA_CODE: 10305,
  MFA_ALREADY_ENABLED: 10306,
  MFA_NOT_ENABLED: 10307,
  MFA_CHALLENGE_EXPIRED: 10309,
  INVALID_VERIFICATION_CODE: 10310,
  EMAIL_NOT_VERIFIED: 10203,
  INVALID_RESET_CODE: 10312,
  CODE_REQUESTED_TOO_SOON: 10311,
  INVALID_GOOGLE_TOKEN: 10313,
  GOOGLE_SIGN_IN_UNAVAILABLE: 10314,
  ACCOUNT_EXISTS_USE_PASSWORD: 10315,
  GOOGLE_NOT_LINKED: 10316,
  PASSWORD_REQUIRED_BEFORE_UNLINK: 10317,
  RATE_LIMIT_EXCEEDED: 10003,
  INSUFFICIENT_BALANCE: 12001,
  SYMBOL_NOT_TRADING: 20002,
  ORDER_NOT_FOUND: 20601,
  ORDER_NOT_CANCELABLE: 20401,
} as const;

export class BffError extends Error {
  constructor(
    readonly code: number,
    readonly status: number,
    message: string,
  ) {
    super(message);
    this.name = "BffError";
  }

  /** By code, never by status: a wrong password (10301) or 2FA code (10305) is a 401 too. */
  get isUnauthenticated(): boolean {
    return this.code === BffCode.NOT_AUTHENTICATED;
  }
}

export class BffUnreachableError extends Error {
  constructor(cause: unknown) {
    super("Could not reach the exchange. Check your connection.");
    this.name = "BffUnreachableError";
    this.cause = cause;
  }
}
