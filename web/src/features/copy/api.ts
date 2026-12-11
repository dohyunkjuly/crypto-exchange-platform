import { api } from "@/lib/bff/client";
import type { ApiKey, CreatedApiKey, NewSubAccountApiKey } from "@/features/my/shared/api";

export type Leader = { id: string; displayName: string; bio: string | null; followers: number; accepting: boolean; since: string; portfolioShown: boolean; profitShareBps: number; stats: LeaderStats | null };
export type Terms = {
  quoteAsset: string; minFixedRatioAmount: string; minFixedAmount: string; profitShareBps: number; maxCopies: number;
  maxFollowers: number; failureLimit: number; leadMinBalance: string;
};
export type LeaderStats = {
  days7: Window; days30: Window; days90: Window; copySuccessRate: string | null; fundsCopying: string;
  series: { day: string; value: string }[]; asOf: string;
};
export type CopyMode = "FIXED_RATIO" | "FIXED_AMOUNT";
export type FollowStatus = "ACTIVE" | "CLOSING" | "CLOSED";
export type CloseReason = "STOPPED" | "FAILURES" | "LEADER_CLOSED" | "LEADER_SUSPENDED";
export type Holding = { asset: string; available: string; locked: string };
export type Follow = {
  id: string; leaderId: string; leaderName: string; mode: CopyMode; amountPerOrder: string | null;
  slippageCapBps: number;
  status: FollowStatus; closeReason: CloseReason | null; failuresInRow: number;
  profitShareBps: number; realizedProfit: string; sharedProfit: string;
  value: string;
  createdAt: string; closedAt: string | null; holdings: Holding[];
};
export type CopyResult = "PLACED" | "FILLED" | "FAILED" | "SKIPPED";
export type CopyReason = "NOTHING_TO_SELL" | "INSUFFICIENT_BALANCE" | "BELOW_MINIMUM" | "MARKET_CLOSED" | "ORDER_LIMIT"
  | "NOT_ELIGIBLE" | "NOT_FILLED" | "REJECTED" | "REFUSED" | "MARKET_PAUSED";
export type CopyLine = {
  id: string; symbol: string; side: "BUY" | "SELL"; status: CopyResult; reason: CopyReason | null;
  orderId: string | null; closing: boolean; createdAt: string;
  filled: string | null; averagePrice: string | null; total: string | null;
};

export const fetchLeaders = (signal?: AbortSignal) => api<{ leaders: Leader[]; terms: Terms }>("/bff/copy/leaders", { signal });
export type LeaderProfile = { leader: Leader; terms: Terms; leadingBalance: string | null; portfolio: Portfolio | null };
export type Portfolio = { holdings: { asset: string; amount: string; value: string | null }[] };
export type LeadTrade = { time: string; symbol: string; side: "BUY" | "SELL"; price: string; quantity: string; quoteQuantity: string };
export const fetchLeader = (id: string, signal?: AbortSignal) => api<LeaderProfile>(`/bff/copy/leaders/${id}`, { signal });
export const fetchFollows = (signal?: AbortSignal) => api<Follow[]>("/bff/copy/follows", { signal });
export type ShareLine = { id: string; trigger: "WEEKLY" | "CLOSE" | "WITHDRAWAL"; due: string; paid: string; createdAt: string };
export const fetchFollow = (id: string, signal?: AbortSignal) =>
  api<{ follow: Follow }>(`/bff/copy/follows/${id}`, { signal });
export const PER_PAGE = 20;
export const fetchCopies = (id: string, page: number, signal?: AbortSignal) =>
  api<CopyLine[]>(`/bff/copy/follows/${id}/copies?page=${page}`, { signal });
export const fetchShares = (id: string, page: number, signal?: AbortSignal) =>
  api<ShareLine[]>(`/bff/copy/follows/${id}/shares?page=${page}`, { signal });
export const fetchLeaderTrades = (id: string, page: number, signal?: AbortSignal) =>
  api<LeadTrade[]>(`/bff/copy/leaders/${id}/trades?page=${page}`, { signal });

/** `followId` is made by the caller once per form: a request sent twice is one follow. */
export const follow = (body: { followId: string; leaderId: string; mode: CopyMode; amount: string; amountPerOrder?: string; slippageCapBps: number }) =>
  api<Follow>("/bff/copy/follows", { method: "POST", body });
export const addFunds = ({ id, ...body }: { id: string; transferId: string; amount: string }) =>
  api<void>(`/bff/copy/follows/${id}/deposits`, { method: "POST", body });
export const removeFunds = ({ id, ...body }: { id: string; transferId: string; amount: string }) =>
  api<void>(`/bff/copy/follows/${id}/withdrawals`, { method: "POST", body });
export const stopCopying = (id: string) => api<void>(`/bff/copy/follows/${id}/stop`, { method: "POST", body: {} });

export type LeadState = "ACTIVE" | "UNAVAILABLE" | "CLOSED";
export type Window = { return: string | null; pnl: string | null; maxDrawdown: string | null };
export type MyLead = { id: string; displayName: string; bio: string | null; status: LeadState; followers: number; hasAccount: boolean; portfolioShown: boolean; earned: string; holdings: Holding[] };
export const setPortfolioShown = (shown: boolean) => api<MyLead>("/bff/copy/lead/portfolio", { method: "PATCH", body: { shown } });
export type LeadPage = { lead: MyLead | null; quoteAsset: string; minBalance: string; maxBalance: string };

export const fetchLead = (signal?: AbortSignal) => api<LeadPage>("/bff/copy/lead", { signal });
export const applyToLead = (body: { displayName: string; bio?: string; showPortfolio: boolean; transferId: string; amount: string }) =>
  api<MyLead>("/bff/copy/lead/apply", { method: "POST", body });
export const fundLead = (body: { transferId: string; amount: string }) => api<void>("/bff/copy/lead/deposits", { method: "POST", body });
export const withdrawLead = (body: { transferId: string; asset: string; amount: string }) =>
  api<void>("/bff/copy/lead/withdrawals", { method: "POST", body });
export const stopLeading = () => api<MyLead>("/bff/copy/lead/close", { method: "POST", body: {} });
export const fetchLeadApiKeys = (signal?: AbortSignal) => api<ApiKey[]>("/bff/copy/lead/api-keys", { signal });
export const createLeadApiKey = (key: NewSubAccountApiKey) => api<CreatedApiKey>("/bff/copy/lead/api-keys", { method: "POST", body: key });
export const revokeLeadApiKey = (keyId: string) => api<void>(`/bff/copy/lead/api-keys/${keyId}`, { method: "DELETE" });
