import type { Summary } from "./api";

export function StatusWord({ user, masterSuspended = false }: { user: Summary; masterSuspended?: boolean }) {
  if (user.status === "SUSPENDED") {
    return (
      <span className="pill pill-bad" title={user.frozenReason ?? undefined}>
        {user.frozenWithMaster ? "Frozen with master" : "Frozen"}
      </span>
    );
  }
  if (user.status === "CLOSED") return <span className="pill pill-off">Closed</span>;
  if (user.tradingSuspendedAt) {
    return <span className="pill pill-warn" title={user.tradingSuspendedReason ?? undefined}>Trading suspended</span>;
  }
  if (masterSuspended) return <span className="pill pill-warn">Trading suspended with master</span>;
  return <span className="pill pill-ok">Active</span>;
}
