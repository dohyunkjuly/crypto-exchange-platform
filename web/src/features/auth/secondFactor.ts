import { BffCode, BffError } from "@/lib/bff/errors";

/** A missing code answers INVALID_MFA_CODE (10305) like a wrong one, so 10305 counts only when no code was sent. */
export function needsSecondFactor(error: unknown, sentMfaCode: string | undefined): boolean {
  if (!(error instanceof BffError)) return false;
  return error.code === BffCode.MFA_REQUIRED || (error.code === BffCode.INVALID_MFA_CODE && !sentMfaCode);
}
