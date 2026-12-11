import { compare, isNegative, isValidDecimal, isZero, subtract } from "@/lib/money";

export function withdrawable(held: string, minBalance: string): string {
  const left = subtract(held, minBalance);
  return isNegative(left) ? "0" : left;
}

export function exceeds(amount: string, available: string): boolean {
  return isValidDecimal(amount) && compare(amount, available) > 0;
}

export function below(amount: string, minimum: string): boolean {
  return isValidDecimal(amount) && compare(amount, minimum) < 0;
}

export function tone(value: string): "" | "text-up" | "text-down" {
  if (isZero(value)) return "";
  return isNegative(value) ? "text-down" : "text-up";
}

export function compareFigures(a: string | null | undefined, b: string | null | undefined, by: "maxDrawdown" | "other"): number {
  if (a == null && b == null) return 0;
  if (a == null) return 1;
  if (b == null) return -1;
  return by === "maxDrawdown" ? compare(a, b) : compare(b, a);
}
