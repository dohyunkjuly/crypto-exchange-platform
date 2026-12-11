import { api } from "@/lib/bff/client";

export const MIN_PASSWORD_LENGTH = 12;

export type User = {
  id: number;
  email: string;
  name: string | null;
  emailVerified: boolean;
  status: string;
};

export type LoginOutcome =
  | { mfaRequired: false; user: User }
  | { mfaRequired: true; challengeToken: string };

type LoginResponse = { mfaRequired: boolean; challengeToken: string | null; user: User | null };

function toOutcome(response: LoginResponse): LoginOutcome {
  if (response.mfaRequired) {
    if (!response.challengeToken) {
      throw new Error("server asked for MFA without issuing a challenge token");
    }
    return { mfaRequired: true, challengeToken: response.challengeToken };
  }
  if (!response.user) {
    throw new Error("server reported a session with no user");
  }
  return { mfaRequired: false, user: response.user };
}

export async function login(email: string, password: string): Promise<LoginOutcome> {
  return toOutcome(await api<LoginResponse>("/bff/auth/login", {
    method: "POST",
    body: { email, password },
  }));
}

export async function completeMfaLogin(challengeToken: string, code: string): Promise<User> {
  return api<User>("/bff/auth/login/mfa", {
    method: "POST",
    body: { challengeToken, code },
  });
}

export async function signInWithGoogle(idToken: string): Promise<LoginOutcome> {
  return toOutcome(await api<LoginResponse>("/bff/auth/google", {
    method: "POST",
    body: { idToken },
  }));
}

export async function register(email: string, password: string, name: string): Promise<User> {
  return api<User>("/bff/auth/register", {
    method: "POST",
    body: { email, password, name: name.trim() || null },
  });
}

export async function fetchMe(signal?: AbortSignal): Promise<User> {
  return api<User>("/bff/auth/me", { signal });
}

export async function logout(): Promise<void> {
  return api<void>("/bff/auth/session", { method: "DELETE" });
}

export async function logoutEverywhere(): Promise<void> {
  return api<void>("/bff/auth/sessions", { method: "DELETE" });
}

export async function verifyEmail(code: string): Promise<void> {
  return api<void>("/bff/auth/verify-email", { method: "POST", body: { code } });
}

export async function resendVerification(): Promise<void> {
  return api<void>("/bff/auth/verify-email/resend", { method: "POST", body: {} });
}

/** Always succeeds: the server will not confirm an address exists, so the UI must not either. */
export async function requestPasswordReset(email: string): Promise<void> {
  return api<void>("/bff/auth/password-reset", { method: "POST", body: { email } });
}

export async function confirmPasswordReset(args: {
  email: string;
  code: string;
  newPassword: string;
  mfaCode?: string;
}): Promise<void> {
  return api<void>("/bff/auth/password-reset/confirm", {
    method: "POST",
    body: { ...args, mfaCode: args.mfaCode?.trim() || null },
  });
}
