"use client";

import { useSyncExternalStore } from "react";

const KEY = "trading-account";
const listeners = new Set<() => void>();
let cache: string | null = null;
const read = () => { try { return sessionStorage.getItem(KEY) ?? ""; } catch { return ""; } };
const snapshot = () => (cache ??= read());

export type TradingAccount = "lead" | undefined;

export function setTradingAccount(account: TradingAccount) {
  cache = account ?? "";
  try { sessionStorage.setItem(KEY, cache); } catch { /* not persisted; still applied this session */ }
  listeners.forEach((cb) => cb());
}

/** Per tab only: a new tab starts on the customer's own account, since trading as the wrong account is worse. */
export function useTradingAccount(): [TradingAccount, (account: TradingAccount) => void] {
  const raw = useSyncExternalStore((cb) => { listeners.add(cb); return () => listeners.delete(cb); }, snapshot, () => "");
  return [raw === "lead" ? "lead" : undefined, setTradingAccount];
}
