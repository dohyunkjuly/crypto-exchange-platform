import { api } from "@/lib/api";

export type Flow = { fees: string; rebates: string; net: string };

export type AssetLine = {
  symbol: string;
  name: string;
  displayDecimals: number;
  customerAvailable: string;
  customerLocked: string;
  customerTotal: string;
  holders: number;
  feeAccount: string;
  treasuryAccount: string;
  periods: Record<Period, Flow>;
};

export type Period = "today" | "week" | "month" | "all";

export type Treasury = { assets: AssetLine[]; sweptAt: string | null };

export const fetchTreasury = () => api<Treasury>("/admin/treasury");

export type Day = { day: string; fees: string; rebates: string };

export const fetchRevenue = (asset: string, days = 30) =>
  api<Day[]>(`/admin/treasury/revenue?asset=${encodeURIComponent(asset)}&days=${days}`);

export type Move = { at: string; kind: "FEES_TO_TREASURY" | "PAYOUT"; admin: string | null; asset: string; amount: string; to: string | null; reason: string };

/** Both moves carry an id made once per dialog, so a repeated request moves money once. */
export const moveFees = (body: { id: string; asset: string; amount: string; reason: string }, totp: string) =>
  api<Treasury>("/admin/treasury/fee-moves", { method: "POST", body, totp });

export const payOut = (body: { id: string; customer: string; asset: string; amount: string; reason: string }, totp: string) =>
  api<Treasury>("/admin/treasury/payouts", { method: "POST", body, totp });

export const fetchMoves = () => api<Move[]>("/admin/treasury/moves");
