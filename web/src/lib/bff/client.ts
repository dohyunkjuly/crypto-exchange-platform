import { BFF_ORIGIN } from "@/lib/env";
import { BffError, BffUnreachableError } from "./errors";

type Envelope<T> = {
  status: string;
  code: number;
  data: T | null;
  message: string | null;
};

type Options = {
  method?: "GET" | "POST" | "PATCH" | "DELETE";
  body?: unknown;
  signal?: AbortSignal;
  account?: "lead";
};

export async function api<T>(path: string, options: Options = {}): Promise<T> {
  const { method = "GET", body, signal, account } = options;
  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (account) headers["X-Trading-Account"] = account;

  let response: Response;
  try {
    response = await fetch(`${BFF_ORIGIN}${path}`, {
      method,
      signal,
      // Not optional: a cross-origin fetch sends no session cookie unless asked, and every call 401s.
      credentials: "include",
      headers: Object.keys(headers).length ? headers : undefined,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch (cause) {
    if (cause instanceof DOMException && cause.name === "AbortError") {
      throw cause;
    }
    throw new BffUnreachableError(cause);
  }

  if (response.status === 204) {
    return undefined as T;
  }

  let envelope: Envelope<T>;
  try {
    envelope = (await response.json()) as Envelope<T>;
  } catch {
    throw new BffError(
      -1,
      response.status,
      `web-bff returned ${response.status} with a non-JSON body`,
    );
  }

  if (!response.ok) {
    throw new BffError(
      envelope.code,
      response.status,
      envelope.message ?? `Request failed (${response.status})`,
    );
  }

  return envelope.data as T;
}
