import { ADMIN_BFF_ORIGIN } from "./env";

export class AdminApiError extends Error {
  constructor(
    readonly code: number,
    readonly status: number,
    message: string,
  ) {
    super(message);
  }

  get notAuthenticated(): boolean {
    return this.code === 10403;
  }
}

type Envelope<T> = { status: string; code: number; data: T | null; message: string | null };

type Options = {
  method?: "GET" | "POST" | "PATCH" | "DELETE";
  body?: unknown;
  totp?: string;
};

/** `credentials: "include"`: the session cookie is cross-origin. Never retried. */
export async function api<T>(path: string, options: Options = {}): Promise<T> {
  const { method = "GET", body, totp } = options;
  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (totp) headers["X-Admin-TOTP"] = totp;

  let response: Response;
  try {
    response = await fetch(`${ADMIN_BFF_ORIGIN}${path}`, {
      method,
      credentials: "include",
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch (cause) {
    throw new AdminApiError(-1, 0, `admin-bff is unreachable (${String(cause)})`);
  }
  if (response.status === 204) return undefined as T;

  let envelope: Envelope<T>;
  try {
    envelope = (await response.json()) as Envelope<T>;
  } catch {
    throw new AdminApiError(-1, response.status, `admin-bff returned ${response.status} with no JSON`);
  }
  if (!response.ok) {
    throw new AdminApiError(envelope.code, response.status, envelope.message ?? `Request failed (${response.status})`);
  }
  return envelope.data as T;
}

export type Chunk<T> = { items: T[]; page: number; size: number; more: boolean };
