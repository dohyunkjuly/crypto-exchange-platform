import { describe, expect, it } from "vitest";
import { below, exceeds, withdrawable } from "./copyMath";

describe("copyMath", () => {
  it("takes the minimum off what is held, exactly", () => {
    expect(withdrawable("100.3", "100")).toBe("0.3");
    expect(withdrawable("100", "100")).toBe("0");
    expect(withdrawable("99.99999999", "100")).toBe("0");
    expect(withdrawable("0.00000001", "0")).toBe("0.00000001");
  });

  it("treats an untyped or malformed amount as neither too much nor too little", () => {
    expect(exceeds("", "10")).toBe(false);
    expect(exceeds("1.2.3", "10")).toBe(false);
    expect(below("", "10")).toBe(false);
    expect(exceeds("10.00000001", "10")).toBe(true);
    expect(exceeds("10", "10")).toBe(false);
    expect(below("9.99999999", "10")).toBe(true);
  });
});
