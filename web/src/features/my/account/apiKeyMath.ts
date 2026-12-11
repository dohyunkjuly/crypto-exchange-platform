import type { ApiKey, KycStatus, MfaStatus } from "../shared/api";

export function parseAllowlist(text: string): string[] {
  return [...new Set(text.split(/[\s,]+/).map((s) => s.trim()).filter(Boolean))];
}

export type Expiry = "never" | "30" | "90" | "365";
export const expiresAtFor = (expiry: Expiry, now: Date): string | null =>
  expiry === "never" ? null : new Date(now.getTime() + Number(expiry) * 86_400_000).toISOString();

export type KeyStatus = "active" | "revoked" | "expired";
export function keyStatus(key: Pick<ApiKey, "revokedAt" | "expiresAt">, now: Date): KeyStatus {
  if (key.revokedAt) return "revoked";
  if (key.expiresAt && Date.parse(key.expiresAt) <= now.getTime()) return "expired";
  return "active";
}

export const maskKey = (key: string) => (key.length <= 12 ? key : `${key.slice(0, 6)}…${key.slice(-4)}`);

const LEVELS = ["NONE", "BASIC", "INTERMEDIATE", "ADVANCED"];
export type Blocker = "kyc" | "mfa";

export function apiKeyBlockers(kyc: KycStatus, mfa: MfaStatus, now: Date): Blocker[] {
  const current = !kyc.expiresAt || Date.parse(kyc.expiresAt) > now.getTime();
  const blockers: Blocker[] = [];
  if (LEVELS.indexOf(kyc.level) < LEVELS.indexOf("INTERMEDIATE") || !current) blockers.push("kyc");
  if (!mfa.enabled) blockers.push("mfa");
  return blockers;
}
