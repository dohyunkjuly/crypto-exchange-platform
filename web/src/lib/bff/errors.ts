export const BffCode = {
  INVALID_CREDENTIALS: 2001,
  TOO_MANY_ATTEMPTS: 2002,
  EMAIL_ALREADY_REGISTERED: 2003,
  NOT_AUTHENTICATED: 2004,
  KYC_REQUIRED: 2007,
  MFA_REQUIRED: 2008,
  INVALID_MFA_CODE: 2009,
  MFA_ALREADY_ENABLED: 2010,
  MFA_NOT_ENABLED: 2011,
  MFA_CHALLENGE_EXPIRED: 2013,
  INVALID_VERIFICATION_CODE: 2014,
  EMAIL_NOT_VERIFIED: 2015,
  INVALID_RESET_CODE: 2020,
  CODE_REQUESTED_TOO_SOON: 2021,
  INVALID_GOOGLE_TOKEN: 2017,
  GOOGLE_SIGN_IN_UNAVAILABLE: 2018,
  ACCOUNT_EXISTS_USE_PASSWORD: 2019,
  GOOGLE_NOT_LINKED: 2022,
  PASSWORD_REQUIRED_BEFORE_UNLINK: 2023,
  RATE_LIMIT_EXCEEDED: 3001,
  INSUFFICIENT_BALANCE: 4001,
  SYMBOL_NOT_TRADING: 5002,
  ORDER_NOT_FOUND: 5015,
  ORDER_NOT_CANCELABLE: 5016,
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

  /** By code, never by status: a wrong password (2001) or 2FA code (2009) is a 401 too. */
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
