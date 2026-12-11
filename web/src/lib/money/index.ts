/** Arithmetic on decimal strings, via BigInt: never a float (docs/reference/money.md). */

type Decimal = { units: bigint; scale: number };

const DECIMAL = /^-?\d+(\.\d+)?$/;

export function isValidDecimal(value: string): boolean {
  return DECIMAL.test(value.trim());
}

function parse(value: string): Decimal {
  const trimmed = value.trim();
  if (!DECIMAL.test(trimmed)) {
    throw new Error(`not a decimal: "${value}"`);
  }
  const [whole, fraction = ""] = trimmed.split(".");
  // Concatenating before BigInt keeps the sign of "-0.5", whose whole part is "-0".
  return { units: BigInt(whole + fraction), scale: fraction.length };
}

function align(a: Decimal, b: Decimal): [bigint, bigint, number] {
  const scale = Math.max(a.scale, b.scale);
  return [
    a.units * 10n ** BigInt(scale - a.scale),
    b.units * 10n ** BigInt(scale - b.scale),
    scale,
  ];
}

function render({ units, scale }: Decimal): string {
  if (scale === 0) {
    return units.toString();
  }
  const negative = units < 0n;
  const digits = (negative ? -units : units).toString().padStart(scale + 1, "0");
  const whole = digits.slice(0, digits.length - scale);
  const fraction = digits.slice(digits.length - scale);
  return `${negative ? "-" : ""}${whole}.${fraction}`;
}

export function compare(a: string, b: string): number {
  const [left, right] = align(parse(a), parse(b));
  return left < right ? -1 : left > right ? 1 : 0;
}

export function add(a: string, b: string): string {
  const [left, right, scale] = align(parse(a), parse(b));
  return render({ units: left + right, scale });
}

export function subtract(a: string, b: string): string {
  const [left, right, scale] = align(parse(a), parse(b));
  return render({ units: left - right, scale });
}

export function multiply(a: string, b: string): string {
  const left = parse(a);
  const right = parse(b);
  return render({ units: left.units * right.units, scale: left.scale + right.scale });
}

export function isZero(value: string): boolean {
  return parse(value).units === 0n;
}

export function positive(value: string): boolean {
  return isValidDecimal(value) && parse(value).units > 0n;
}

export function sum(values: string[]): string {
  return values.reduce(add, "0");
}

export function sanitizeAmount(typed: string): string {
  const digitsAndDots = typed.replace(/[^\d.]/g, "");
  const dot = digitsAndDots.indexOf(".");
  if (dot === -1) return digitsAndDots;
  return digitsAndDots.slice(0, dot + 1) + digitsAndDots.slice(dot + 1).replace(/\./g, "");
}

export function isNegative(value: string): boolean {
  return parse(value).units < 0n;
}

export function roundToStep(value: string, step: string, direction: "down" | "up"): string {
  const stepDecimal = parse(step);
  if (stepDecimal.units <= 0n) {
    throw new Error(`step must be positive, got "${step}"`);
  }
  const [units, stepUnits] = align(parse(value), stepDecimal);

  let steps = units / stepUnits;
  const remainder = units % stepUnits;
  if (remainder !== 0n) {
    if (direction === "down" && units < 0n) {
      steps -= 1n;
    } else if (direction === "up" && units > 0n) {
      steps += 1n;
    }
  }

  return render({ units: steps * stepDecimal.units, scale: stepDecimal.scale });
}

export function toFixed(value: string, decimals: number): string {
  const parsed = parse(value);
  if (decimals >= parsed.scale) {
    return render({
      units: parsed.units * 10n ** BigInt(decimals - parsed.scale),
      scale: decimals,
    });
  }
  const divisor = 10n ** BigInt(parsed.scale - decimals);
  const negative = parsed.units < 0n;
  const magnitude = negative ? -parsed.units : parsed.units;
  let quotient = magnitude / divisor;
  if ((magnitude % divisor) * 2n >= divisor) {
    quotient += 1n;
  }
  return render({ units: negative ? -quotient : quotient, scale: decimals });
}

export function scaleOf(value: string): number {
  return parse(value).scale;
}

export function divide(a: string, b: string, decimals: number): string {
  const left = parse(a);
  const right = parse(b);
  if (right.units === 0n) {
    throw new Error("division by zero");
  }
  const lifted = left.units * 10n ** BigInt(decimals + right.scale);
  const quotient = lifted / (right.units * 10n ** BigInt(left.scale));
  return render({ units: quotient, scale: decimals });
}
