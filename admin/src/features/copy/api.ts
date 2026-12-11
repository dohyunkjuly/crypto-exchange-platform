import { api } from "@/lib/api";

export type LeaderStatus = "ACTIVE" | "SUSPENDED" | "CLOSED";

export type Leader = {
  id: string; userId: number; email: string; displayName: string; bio: string | null; status: LeaderStatus;
  followers: number; leadUserId: number | null; appliedAt: string; reviewedAt: string | null; reviewReason: string | null;
  profitShareBps: number | null;
};
export type Leaders = { items: Leader[]; total: number; page: number; size: number };

export type Decision = "suspend" | "reinstate";

export const fetchLeaders = (status: LeaderStatus, page: number, size = 25) =>
  api<Leaders>(`/admin/copy/leaders?status=${status}&page=${page}&size=${size}`);
export const decideLeader = (id: string, decision: Decision, reason: string | null, totp: string) =>
  api<Leader>(`/admin/copy/leaders/${id}/${decision}`, { method: "POST", body: reason === null ? undefined : { reason }, totp });
export const setLeaderProfitShare = (id: string, profitShareBps: number | null, totp: string) =>
  api<Leader>(`/admin/copy/leaders/${id}/profit-share`, { method: "PATCH", body: { profitShareBps }, totp });

export type CopySettings = {
  profitShareBps: number; failureLimit: number; maxFollowersPerLeader: number; maxCopiesPerUser: number;
  minFixedRatioAmount: string; minFixedAmount: string; leadMinBalance: string; leadMaxBalance: string;
  closeSellThreshold: string;
  updatedAt: string;
};
export type CopySettingsBody = Omit<CopySettings, "updatedAt">;

export const fetchCopySettings = () => api<CopySettings>("/admin/copy/settings");
export const saveCopySettings = (body: CopySettingsBody, totp: string) =>
  api<CopySettings>("/admin/copy/settings", { method: "PATCH", body, totp });
