import { api } from "@/lib/bff/client";

export type Balance = { asset: string; available: string; locked: string; total: string; version: number };
export type Asset = { symbol: string; name: string; assetType: string; displayDecimals: number };
export type KycStatus = { status: string; level: string; submittedAt: string | null; reviewedAt: string | null; expiresAt: string | null; rejectionReason: string | null };
export type MfaStatus = { enabled: boolean; recoveryCodesRemaining: number; enabledAt: string | null };
export type ApiKey = {
  id: string; apiKey: string; label: string; canRead: boolean; canTrade: boolean; canWithdraw: boolean;
  ipAllowlist: string[]; lastUsedAt: string | null; expiresAt: string | null; createdAt: string;
  revokedAt: string | null; revokedReason: string | null;
};
export type FeeRates = { makerBps: number; takerBps: number; makerPercent: string; takerPercent: string; tierLevel: number | null; tierName: string | null; custom: boolean };

export const fetchBalances = (signal?: AbortSignal, account?: "lead") => api<Balance[]>("/bff/wallet/balances", { signal, account });
export const balancesKey = (account?: "lead") => (account ? ["balances", account] : ["balances"]);
export const fetchAssets = (signal?: AbortSignal) => api<Asset[]>("/bff/wallet/assets", { signal });
export const fetchKyc = (signal?: AbortSignal) => api<KycStatus>("/bff/kyc", { signal });
export const fetchMfa = (signal?: AbortSignal) => api<MfaStatus>("/bff/mfa", { signal });
export const fetchApiKeys = (signal?: AbortSignal) => api<ApiKey[]>("/bff/api-keys", { signal });
export const fetchFees = (signal?: AbortSignal) => api<FeeRates>("/bff/fees", { signal });


export type Order = {
  orderId: string; clientOrderId: string | null; symbol: string; side: "BUY" | "SELL"; orderType: string;
  timeInForce: string | null; status: string; price: string | null; stopPrice: string | null;
  trailingDeltaBps: number | null; triggerDirection: "RISE" | "FALL" | null;
  quantity: string | null; quoteOrderQty: string | null; filledQuantity: string; remainingQuantity: string | null;
  cumulativeQuoteQuantity: string; averageFillPrice: string | null; rejectReason: string | null;
  createdAt: string; updatedAt: string;
  amendPending?: boolean;
  amendRejectReason?: string | null;
};
export type MyTrade = {
  tradeId: string; symbol: string; orderId: string; orderType: string | null; price: string; quantity: string; quoteQuantity: string;
  side: "BUY" | "SELL"; isMaker: boolean; fee: string; feeAsset: string; time: string;
};

export type Account = number | "lead";
const named = (a?: Account) => (a === "lead" ? a : undefined);
const ordersBase = (a?: Account) => (typeof a === "number" ? `/bff/sub-accounts/${a}/orders` : "/bff/orders");
const tradesBase = (a?: Account) => (typeof a === "number" ? `/bff/sub-accounts/${a}/trades` : "/bff/trades");
export const openOrdersKey = (a?: Account | null) => (a === undefined ? ["orders", "open"] : ["orders", "open", "sub", a ?? "none"]);
export const fetchOrders = (signal?: AbortSignal, sub?: Account) => api<Order[]>(ordersBase(sub), { signal, account: named(sub) });
export type HistoryFilter = {
  from: string; to: string; symbol?: string; side?: "BUY" | "SELL"; timeField?: "CREATED_AT" | "UPDATED_AT";
};
export type Page = { page: number; size: number };
function historyParams({ page, size }: Page, f: HistoryFilter): string {
  const p = new URLSearchParams({ page: String(page), size: String(size), from: f.from, to: f.to });
  if (f.symbol) p.set("symbol", f.symbol);
  if (f.side) p.set("side", f.side);
  if (f.timeField) p.set("timeField", f.timeField);
  return p.toString();
}
export const fetchOrderHistory = (page: Page, filter: HistoryFilter, signal?: AbortSignal, sub?: Account) =>
  api<Order[]>(`${ordersBase(sub)}/history?${historyParams(page, filter)}`, { signal, account: named(sub) });
export const fetchMyTrades = (page: Page, filter: HistoryFilter, signal?: AbortSignal, sub?: Account) =>
  api<MyTrade[]>(`${tradesBase(sub)}?${historyParams(page, filter)}`, { signal, account: named(sub) });
export const cancelOrder = ({ orderId, sub }: { orderId: string; sub?: Account }) =>
  api<{ orderId: string }>(`${ordersBase(sub)}/${orderId}`, { method: "DELETE", account: named(sub) });

export const amendOrder = ({ orderId, account, ...body }: { orderId: string; account?: "lead"; price?: string; stopPrice?: string; quantity?: string; quoteOrderQty?: string }) =>
  api<{ orderId: string; status: string }>(`/bff/orders/${orderId}`, { method: "PATCH", body, account });

export type KycSubmission = {
  legalFirstName: string; legalLastName: string; dateOfBirth: string;
  nationality: string; residenceCountry: string;
};
export const submitKyc = (body: KycSubmission) => api<KycStatus>("/bff/kyc", { method: "POST", body });

export type KycDetails = {
  legalFirstName?: string; legalLastName?: string; dateOfBirth?: string;
  nationality?: string; residenceCountry?: string;
};
export const fetchKycDetails = (signal?: AbortSignal) => api<KycDetails>("/bff/kyc/details", { signal });
export type CancelAllFilter = { scope: "ALL" | "BOOK" | "TRIGGERS"; symbol?: string; side?: "BUY" | "SELL"; type?: string };
export function cancelAllOrders(f: CancelAllFilter, sub?: Account) {
  const p = new URLSearchParams({ scope: f.scope });
  if (f.symbol) p.set("symbol", f.symbol);
  if (f.side) p.set("side", f.side);
  if (f.type) p.set("type", f.type);
  return api<{ count: number }>(`${ordersBase(sub)}?${p}`, { method: "DELETE", account: named(sub) });
}

export type TotpEnrolment = { secret: string; provisioningUri: string };
export const startTotp = () => api<TotpEnrolment>("/bff/mfa/totp", { method: "POST" });
export const confirmTotp = (code: string) => api<{ recoveryCodes: string[] }>("/bff/mfa/totp/confirm", { method: "POST", body: { code } });
export const regenerateRecoveryCodes = (code: string) => api<{ recoveryCodes: string[] }>("/bff/mfa/recovery-codes", { method: "POST", body: { code } });
export const disableMfa = (code: string) => api<void>("/bff/mfa/disable", { method: "POST", body: { code } });

export type LinkedIdentity = { provider: string; email: string; linkedAt: string; lastLoginAt: string | null };
export const fetchIdentities = (signal?: AbortSignal) => api<LinkedIdentity[]>("/bff/auth/identities", { signal });
export const unlinkGoogle = (password: string) => api<void>("/bff/auth/google/unlink", { method: "POST", body: { password } });

export type NewApiKey = {
  label: string; canRead: boolean; canTrade: boolean; canWithdraw: boolean;
  ipAllowlist: string[]; expiresAt: string | null; mfaCode: string;
};
export type CreatedApiKey = { id: string; apiKey: string; secret: string; label: string; canRead: boolean; canTrade: boolean; canWithdraw: boolean };
export const createApiKey = (key: NewApiKey) => api<CreatedApiKey>("/bff/api-keys", { method: "POST", body: key });
export type ApiKeyEdit = {
  label: string; canTrade: boolean; canWithdraw: boolean; ipAllowlist: string[]; expiresAt: string | null; mfaCode: string;
};
export const updateApiKey = ({ id, ...edit }: ApiKeyEdit & { id: string }) =>
  api<ApiKey>(`/bff/api-keys/${id}`, { method: "PATCH", body: edit });
export const revokeApiKey = (id: string) => api<void>(`/bff/api-keys/${id}`, { method: "DELETE" });

export const changePassword = (body: { newPassword: string; currentPassword?: string; mfaCode?: string }) =>
  api<void>("/bff/auth/password", { method: "POST", body });

export type SubAccount = { id: number; email: string; label: string; frozen: boolean; createdAt: string };
export type Transfer = { transferId: string; fromUserId: number; toUserId: number; asset: string; amount: string; createdAt: string };
export type NewTransfer = { fromUserId: number; toUserId: number; asset: string; amount: string; transferId: string };
export type NewSubAccountApiKey = { label: string; canRead: boolean; canTrade: boolean; ipAllowlist: string[]; expiresAt: string | null; mfaCode: string };

export const fetchSubAccounts = (signal?: AbortSignal) => api<SubAccount[]>("/bff/sub-accounts", { signal });
export const createSubAccount = (body: { label: string }) => api<SubAccount>("/bff/sub-accounts", { method: "POST", body });
export const fetchSubAccountBalances = (id: number, signal?: AbortSignal) => api<Balance[]>(`/bff/sub-accounts/${id}/balances`, { signal });
export const fetchAllSubAccountBalances = (signal?: AbortSignal) => api<Record<string, Balance[]>>("/bff/sub-accounts/balances", { signal });
export const setSubAccountFrozen = ({ id, frozen }: { id: number; frozen: boolean }) =>
  api<SubAccount>(`/bff/sub-accounts/${id}/frozen`, { method: "PATCH", body: { frozen } });
/** `transferId` is ours, so a retry after a timeout is the same transfer -- still never retried automatically. */
export const transfer = (body: NewTransfer) => api<Transfer>("/bff/sub-accounts/transfers", { method: "POST", body });
export const fetchTransfers = (signal?: AbortSignal) => api<Transfer[]>("/bff/sub-accounts/transfers", { signal });
export const fetchSubAccountApiKeys = (id: number, signal?: AbortSignal) => api<ApiKey[]>(`/bff/sub-accounts/${id}/api-keys`, { signal });
export const fetchAllSubAccountApiKeys = (signal?: AbortSignal) => api<Record<string, ApiKey[]>>("/bff/sub-accounts/api-keys", { signal });
export const createSubAccountApiKey = ({ id, ...key }: NewSubAccountApiKey & { id: number }) =>
  api<CreatedApiKey>(`/bff/sub-accounts/${id}/api-keys`, { method: "POST", body: key });
export const revokeSubAccountApiKey = ({ id, keyId }: { id: number; keyId: string }) =>
  api<void>(`/bff/sub-accounts/${id}/api-keys/${keyId}`, { method: "DELETE" });
