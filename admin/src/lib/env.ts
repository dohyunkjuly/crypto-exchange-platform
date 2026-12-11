/** No fallback: a missing URL stops the app. */
function httpOrigin(name: string, value: string | undefined): string {
  if (value === undefined || value.trim() === "") {
    throw new Error(`${name} is not set. Copy .env.example to .env.local.`);
  }
  if (value.trim() === "/") return "";
  let url: URL;
  try {
    url = new URL(value.trim());
  } catch {
    throw new Error(`${name} must be an absolute URL, got "${value}"`);
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") {
    throw new Error(`${name} must be http or https, got "${url.protocol}"`);
  }
  return url.origin;
}

function text(name: string, value: string | undefined): string {
  if (value === undefined || value.trim() === "") {
    throw new Error(`${name} is not set. Copy .env.example to .env.local.`);
  }
  return value.trim();
}

export const EXCHANGE_NAME = text("NEXT_PUBLIC_EXCHANGE_NAME", process.env.NEXT_PUBLIC_EXCHANGE_NAME);

export const ADMIN_BFF_ORIGIN = httpOrigin(
  "NEXT_PUBLIC_ADMIN_BFF_URL",
  process.env.NEXT_PUBLIC_ADMIN_BFF_URL,
);
