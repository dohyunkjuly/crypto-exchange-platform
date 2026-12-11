/** Decimal strings in, decimal strings out. Never parseFloat (docs/reference/money.md). */
export function amount(decimal: string, places: number): string {
  const negative = decimal.startsWith("-");
  const [whole, fraction = ""] = (negative ? decimal.slice(1) : decimal).split(".");
  const padded = places === 0 ? "" : `.${fraction.padEnd(places, "0").slice(0, places)}`;
  return `${negative ? "-" : ""}${grouped(whole)}${padded}`;
}

function grouped(whole: string): string {
  return whole.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
}

export function isZero(decimal: string): boolean {
  return /^-?0*(\.0*)?$/.test(decimal);
}

export function exact(decimal: string): string {
  return amount(decimal, decimal.split(".")[1]?.length ?? 0);
}
