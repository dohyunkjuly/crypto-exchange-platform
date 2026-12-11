import { describe, expect, it } from "vitest";
import { expiresAtFor, parseAllowlist } from "./apiKeyMath";

const NOW = new Date("2026-09-13T00:00:00Z");

describe("parseAllowlist", () => {
  it("takes lines, commas or spaces, and drops blanks and repeats", () => {
    expect(parseAllowlist("1.2.3.4\n10.0.0.0/8, 1.2.3.4  \n\n 5.6.7.8")).toEqual(["1.2.3.4", "10.0.0.0/8", "5.6.7.8"]);
    expect(parseAllowlist("  \n ")).toEqual([]);
  });
});

describe("expiresAtFor", () => {
  it("counts whole days from now, and never means none", () => {
    expect(expiresAtFor("30", NOW)).toBe("2026-10-13T00:00:00.000Z");
    expect(expiresAtFor("never", NOW)).toBeNull();
  });
});
