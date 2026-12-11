import type { DepthLevel, PublicTrade } from "@/features/markets/api";
import { add, compare } from "@/lib/money";

export type BookRow = { price: string; quantity: string; total: string; share: number };

export function cumulative(levels: DepthLevel[]): BookRow[] {
  let running = "0";
  const rows = levels.map((l) => { running = add(running, l.quantity); return { price: l.price, quantity: l.quantity, total: running }; });
  const grand = parseFloat(running) || 1;
  return rows.map((r) => ({ ...r, share: parseFloat(r.total) / grand }));
}

export function bidShare(bids: DepthLevel[], asks: DepthLevel[]): number {
  const sum = (ls: DepthLevel[]) => ls.reduce((acc, l) => add(acc, l.quantity), "0");
  const b = parseFloat(sum(bids)); const a = parseFloat(sum(asks));
  return b + a === 0 ? 0.5 : b / (b + a);
}

export function lastDirection(trades: PublicTrade[]): "up" | "down" | "flat" {
  if (trades.length < 2) return "flat";
  const c = compare(trades[0].price, trades[1].price);
  return c > 0 ? "up" : c < 0 ? "down" : "flat";
}

export function prependTrade(trades: PublicTrade[], trade: PublicTrade, cap: number): PublicTrade[] {
  if (trades.some((t) => t.sequence === trade.sequence)) return trades;
  return [trade, ...trades].slice(0, cap);
}
