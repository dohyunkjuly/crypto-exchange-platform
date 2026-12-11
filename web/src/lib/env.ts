/** No `??` fallbacks: a missing value must stop the app. `NEXT_PUBLIC_` values reach the client bundle: nothing secret goes here. */

function required(name: string, value: string | undefined): string {
  if (value === undefined || value.trim() === "") {
    throw new Error(
      `${name} is not set. Copy .env.example to .env.local -- the app cannot guess where web-bff is.`,
    );
  }
  return value.trim();
}

function httpOrigin(name: string, value: string | undefined): string {
  const raw = required(name, value);
  if (raw === "/") return "";
  let url: URL;
  try {
    url = new URL(raw);
  } catch {
    throw new Error(`${name} must be an absolute URL, got "${raw}"`);
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") {
    throw new Error(`${name} must be http or https, got "${url.protocol}"`);
  }
  return url.origin;
}

export const EXCHANGE_NAME = required("NEXT_PUBLIC_EXCHANGE_NAME", process.env.NEXT_PUBLIC_EXCHANGE_NAME);

export const BFF_ORIGIN = httpOrigin(
  "NEXT_PUBLIC_BFF_URL",
  process.env.NEXT_PUBLIC_BFF_URL,
);

export function bffWsOrigin(): string {
  const origin = BFF_ORIGIN || window.location.origin;
  return origin.replace(/^http/, "ws");
}

export const GOOGLE_CLIENT_ID = process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID?.trim() || null;
