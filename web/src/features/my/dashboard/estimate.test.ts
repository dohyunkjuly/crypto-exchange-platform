import { describe, expect, it } from "vitest";
import { estimateTotal } from "./estimate";

const bal = (asset: string, total: string) => ({ asset, available: total, locked: "0", total, version: 1 });
const tick = (symbol: string, lastPrice: string) => ({ symbol, lastPrice, openPrice: "0", highPrice: "0", lowPrice: "0", priceChange: "0", priceChangePercent: "0", volume: "0", quoteVolume: "0" });

describe("estimateTotal", () => {
  it("values holdings at last price and counts USDT at par", () => {
    const { total, skipped } = estimateTotal(
      [bal("BTC", "0.5"), bal("USDT", "100"), bal("ETH", "2")],
      [tick("BTCUSDT", "60000"), tick("ETHUSDT", "3000.5")],
    );
    expect(total).toBe("36101.0");
    expect(skipped).toEqual([]);
  });

  it("names an asset it could not value rather than counting it as zero silently", () => {
    const { total, skipped } = estimateTotal([bal("DOGE", "1000"), bal("USDT", "5")], [tick("BTCUSDT", "1")]);
    expect(total).toBe("5");
    expect(skipped).toEqual(["DOGE"]);
  });
});
