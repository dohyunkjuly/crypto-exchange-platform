import { add, subtract } from "@/lib/money";
import type { Balance, Order } from "../shared/api";

const CANCELABLE = new Set(["NEW", "PARTIALLY_FILLED", "PENDING_TRIGGER"]);
export const isCancelable = (status: string) => CANCELABLE.has(status);

export type Trigger =
  | { kind: "price"; op: "≥" | "≤"; price: string }
  | { kind: "trailing"; percent: string; activation: string | null };

export function triggerOf(o: Pick<Order, "stopPrice" | "trailingDeltaBps" | "triggerDirection">): Trigger | null {
  if (o.trailingDeltaBps != null) return { kind: "trailing", percent: `${o.trailingDeltaBps / 100}%`, activation: o.stopPrice };
  if (!o.stopPrice || !o.triggerDirection) return null;
  return { kind: "price", op: o.triggerDirection === "RISE" ? "≥" : "≤", price: o.stopPrice };
}

export type OrderUpdate = {
  orderId: string; status: string | null; symbol?: string; executedQuantity?: string | null; remainingQuantity?: string | null; time?: string;
  lastFillQuantity?: string | null;
  order?: Order | null;
  rejectReason?: string | null;
  cancelReason?: string | null;
  amend?: { rejectReason: string | null; price: string | null; stopPrice: string | null; quantity: string | null } | null;
};
const ACCEPTED = new Set(["NEW", "PENDING_TRIGGER"]);
const LIVE = new Set(["PENDING_TRIGGER", "NEW", "PARTIALLY_FILLED", "PENDING_CANCEL"]);

export function applyOrderUpdate(list: Order[] | undefined, u: OrderUpdate): Order[] | "refetch" | "closed" | undefined {
  if (!list) return undefined;
  const i = list.findIndex((o) => o.orderId === u.orderId);
  if (u.amend) return i < 0 ? list : list.map((x, j) => (j === i ? amended(x, u) : x));
  if (u.status === null || !LIVE.has(u.status)) return i < 0 ? "closed" : list.filter((_, j) => j !== i);
  if (i < 0) {
    if (u.order) return insertNewestFirst(list, u.order);
    return ACCEPTED.has(u.status) ? "refetch" : list;
  }
  const o = list[i];
  const next: Order = {
    ...o,
    status: u.status,
    filledQuantity: filledAfter(o, u),
    remainingQuantity: o.remainingQuantity === null ? null : u.remainingQuantity ?? o.remainingQuantity,
    updatedAt: u.time ?? o.updatedAt,
  };
  return list.map((x, j) => (j === i ? next : x));
}

/** Quantity less what remains, so a repeated frame cannot count twice; a quote-sized order adds the fill's own. */
function filledAfter(o: Order, u: OrderUpdate): string {
  if (u.executedQuantity) return u.executedQuantity;
  if (!u.lastFillQuantity) return o.filledQuantity;
  if (o.quantity && u.remainingQuantity) return subtract(o.quantity, u.remainingQuantity);
  return add(o.filledQuantity, u.lastFillQuantity);
}

function amended(o: Order, u: OrderUpdate): Order {
  const a = u.amend!;
  if (a.rejectReason) return { ...o, amendPending: false, amendRejectReason: a.rejectReason };
  const quoteSized = o.quoteOrderQty != null;
  return {
    ...o,
    status: u.status ?? o.status,
    price: a.price ?? o.price,
    stopPrice: a.stopPrice ?? o.stopPrice,
    quantity: quoteSized ? o.quantity : a.quantity ?? o.quantity,
    quoteOrderQty: quoteSized ? a.quantity ?? o.quoteOrderQty : o.quoteOrderQty,
    filledQuantity: u.executedQuantity ?? o.filledQuantity,
    remainingQuantity: o.remainingQuantity === null ? null : u.remainingQuantity ?? o.remainingQuantity,
    updatedAt: u.time ?? o.updatedAt,
    amendPending: false,
    amendRejectReason: null,
  };
}

function insertNewestFirst(list: Order[], order: Order): Order[] {
  const at = Date.parse(order.createdAt);
  const i = list.findIndex((o) => Date.parse(o.createdAt) < at);
  return i < 0 ? [...list, order] : [...list.slice(0, i), order, ...list.slice(i)];
}

export type BalanceChanged = { asset: string; free: string; locked: string; version: number };

export function applyBalanceChanged(list: Balance[] | undefined, b: BalanceChanged): Balance[] | undefined {
  if (!list) return undefined;
  const row: Balance = { asset: b.asset, available: b.free, locked: b.locked, total: add(b.free, b.locked), version: b.version };
  const i = list.findIndex((x) => x.asset === b.asset);
  if (i < 0) return [...list, row];
  if (list[i].version >= b.version) return undefined;
  return list.map((x, j) => (j === i ? row : x));
}

export function withoutClosed(list: Order[], closed: Set<string>): Order[] {
  return closed.size && list.some((o) => closed.has(o.orderId)) ? list.filter((o) => !closed.has(o.orderId)) : list;
}

export type OrderToastKind = "placed" | "armed" | "filled" | "canceled" | "rejected" | "expired" | "amended" | "amendRejected";
export type OrderToast = {
  tone: "success" | "error" | "info";
  kind: OrderToastKind;
  symbol: string;
  side?: "BUY" | "SELL";
  quantity?: string;
  reason?: string;
};

export function toastForUpdate(u: OrderUpdate, order?: Order): OrderToast | null {
  const at = { symbol: u.symbol ?? order?.symbol ?? "", side: order?.side ?? u.order?.side };
  if (u.amend) {
    return u.amend.rejectReason
      ? { tone: "error", kind: "amendRejected", ...at, reason: u.amend.rejectReason }
      : { tone: "success", kind: "amended", ...at };
  }
  switch (u.status) {
    case "NEW":
      return { tone: "success", kind: "placed", ...at };
    case "PENDING_TRIGGER":
      return { tone: "success", kind: "armed", ...at };
    case "FILLED":
      return { tone: "success", kind: "filled", ...at, quantity: u.executedQuantity ?? order?.filledQuantity };
    case "CANCELED":
      return { tone: "info", kind: "canceled", ...at,
               reason: u.cancelReason && u.cancelReason !== "CANCEL_REASON_USER_REQUESTED" ? u.cancelReason : undefined };
    case "REJECTED":
      return { tone: "error", kind: "rejected", ...at, reason: u.rejectReason ?? undefined };
    case "EXPIRED":
      return { tone: "info", kind: "expired", ...at };
    default:
      return null;
  }
}
