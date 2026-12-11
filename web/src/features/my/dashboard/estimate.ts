import { add, compare, multiply } from "@/lib/money";
import type { Balance } from "../shared/api";
import type { Ticker } from "@/features/markets/api";

export const QUOTE = "USDT";

export const lastPrices = (tickers: Ticker[]) => new Map(tickers.map((t) => [t.symbol, t.lastPrice]));

export function valueOf(asset: string, amount: string, last: Map<string, string>): string | null {
  if (asset === QUOTE) {
    return amount;
  }
  const price = last.get(`${asset}${QUOTE}`);
  return price ? multiply(amount, price) : null;
}

export function estimateTotal(balances: Balance[], tickers: Ticker[]): { total: string; skipped: string[] } {
  const last = lastPrices(tickers);
  let total = "0";
  const skipped: string[] = [];
  for (const b of balances) {
    const value = valueOf(b.asset, b.total, last);
    if (value === null) { skipped.push(b.asset); continue; }
    total = add(total, value);
  }
  return { total, skipped };
}

export type Holding = {
  asset: string;
  name: string;
  total: string;
  decimals: number;
  price: string | null;
  value: string | null;
  changePercent: string | null;
  symbol: string | null;
};

export function holdings(
  balances: { asset: string; total: string }[],
  assets: { symbol: string; name: string; displayDecimals: number }[],
  tickers: Ticker[],
): Holding[] {
  const meta = new Map(assets.map((a) => [a.symbol, a]));
  const byMarket = new Map(tickers.map((tk) => [tk.symbol, tk]));
  const rows = balances
    .filter((b) => compare(b.total, "0") > 0)
    .map((b): Holding => {
      const market = b.asset === QUOTE ? null : `${b.asset}${QUOTE}`;
      const ticker = market ? byMarket.get(market) : undefined;
      const price = b.asset === QUOTE ? "1" : ticker?.lastPrice ?? null;
      return {
        asset: b.asset,
        name: meta.get(b.asset)?.name ?? b.asset,
        total: b.total,
        decimals: meta.get(b.asset)?.displayDecimals ?? 8,
        price,
        value: price ? multiply(b.total, price) : null,
        changePercent: ticker?.priceChangePercent ?? null,
        symbol: ticker ? market : null,
      };
    });
  return rows.sort((a, b) =>
    a.value && b.value ? compare(b.value, a.value) : a.value ? -1 : b.value ? 1 : a.asset.localeCompare(b.asset));
}
