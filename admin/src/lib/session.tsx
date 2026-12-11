"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { AdminApiError, api } from "./api";

export type Admin = { id: number; email: string; role: "VIEWER" | "OPERATOR" | "SUPERADMIN" };

export function useAdmin(): Admin | null {
  const router = useRouter();
  const [admin, setAdmin] = useState<Admin | null>(null);
  useEffect(() => {
    let cancelled = false;
    api<Admin>("/admin/auth/me")
      .then((me) => { if (!cancelled) setAdmin(me); })
      .catch((e: unknown) => {
        if (e instanceof AdminApiError && e.notAuthenticated) router.replace("/login");
      });
    return () => { cancelled = true; };
  }, [router]);
  return admin;
}

export async function logout(): Promise<void> {
  await api("/admin/auth/logout", { method: "POST", body: {} });
}
