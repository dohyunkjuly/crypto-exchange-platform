export const DEFAULT_NEXT = "/my/dashboard";

/** An unvalidated `?next=` is an open redirect, and `//evil.example` slips past a naive startsWith("/"). */
export function safeNextPath(search: string): string {
  const requested = new URLSearchParams(search).get("next");
  return requested && requested.startsWith("/") && !requested.startsWith("//")
    ? requested
    : DEFAULT_NEXT;
}

export function currentNextPath(): string {
  return safeNextPath(typeof window === "undefined" ? "" : window.location.search);
}
