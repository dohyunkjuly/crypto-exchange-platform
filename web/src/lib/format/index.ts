import { toFixed } from "@/lib/money";

export function price(value: string, decimals: number): string {
  return withGrouping(toFixed(value, decimals));
}

export function grouped(value: string): string {
  return withGrouping(value);
}

export function signed(value: string, decimals: number): string {
  const fixed = price(value, decimals);
  return fixed.startsWith("-") || /^[0,.]*$/.test(fixed) ? fixed : "+" + fixed;
}

export function percent(value: string): string {
  return (value.startsWith("-") ? "" : "+") + value + "%";
}

/** `parseFloat` is allowed here only because the result is rendered, never compared or sent. */
export function compact(value: string): string {
  const n = parseFloat(value);
  if (!Number.isFinite(n)) return value;
  return new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 2 }).format(n);
}

function withGrouping(fixed: string): string {
  const [whole, frac] = fixed.split(".");
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  return frac === undefined ? grouped : `${grouped}.${frac}`;
}
