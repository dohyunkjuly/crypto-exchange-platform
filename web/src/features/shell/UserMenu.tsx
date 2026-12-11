"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Menu, MenuDivider, MenuItem } from "@/components/ui/Menu";
import { NavIcon } from "@/components/ui/NavIcon";
import { useLogout } from "@/features/auth/session";
import type { User } from "@/features/auth/api";
import { GROUPS, TOP } from "@/features/my/shared/nav";
import { useLocale, useT } from "@/lib/i18n";
import { localePath } from "@/lib/i18n/locales";

export function UserMenu({ user }: { user: User }) {
  const t = useT();
  const locale = useLocale();
  const router = useRouter();
  const logout = useLogout();
  const touch = useCoarsePointer();
  const go = (path: string) => router.push(localePath(locale, path));

  return (
    <Menu label={t("header.account")} trigger={() => <NavIcon name="account" size={20} />}
          openOn={touch ? "click" : "hover"} href={touch ? undefined : "/my/dashboard"} wide>
      {(close) => (
        <>
          {!user.emailVerified && (
            <>
              <MenuItem icon={<NavIcon name="verify" />} onSelect={() => { close(); go("/verify-email"); }} tone="danger">
                {t("header.verifyEmail")}
              </MenuItem>
              <MenuDivider />
            </>
          )}
          {TOP.map((i) => (
            <MenuItem key={i.href} icon={<NavIcon name={i.icon} />} onSelect={() => { close(); go(i.href); }}>
              {t(i.key)}
            </MenuItem>
          ))}
          <MenuItem icon={<NavIcon name="copy" />} onSelect={() => { close(); go("/copy/mine"); }}>{t("menu.copy")}</MenuItem>
          {GROUPS.map((g) => (
            <Group key={g.id} id={g.id} label={t(g.key)} icon={<NavIcon name={g.icon} />}>
              {g.items.map((i) => (
                <MenuItem key={i.href} nested onSelect={() => { close(); go(i.href); }}>{t(i.key)}</MenuItem>
              ))}
            </Group>
          ))}
          <MenuDivider />
          <MenuItem icon={<NavIcon name="signOut" />} tone="muted"
                    onSelect={() => { close(); logout.mutateAsync().finally(() => router.replace(localePath(locale, "/login"))); }}>
            {t("header.signOut")}
          </MenuItem>
        </>
      )}
    </Menu>
  );
}

function Group({ id, label, icon, children }: { id: string; label: string; icon: React.ReactNode; children: React.ReactNode }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <MenuItem icon={icon} aria-expanded={open} aria-controls={`menu-${id}`} onSelect={() => setOpen((o) => !o)}
                trailing={
                  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
                       strokeLinecap="round" strokeLinejoin="round" aria-hidden
                       className={`text-muted transition-transform ${open ? "rotate-180" : ""}`}>
                    <path d="M6 9l6 6 6-6" />
                  </svg>
                }>
        {label}
      </MenuItem>
      {open && <div id={`menu-${id}`}>{children}</div>}
    </>
  );
}

function useCoarsePointer(): boolean {
  const [coarse, setCoarse] = useState(false);
  useEffect(() => {
    if (typeof window.matchMedia !== "function") return;
    const query = window.matchMedia("(pointer: coarse)");
    const read = () => setCoarse(query.matches);
    read();
    query.addEventListener("change", read);
    return () => query.removeEventListener("change", read);
  }, []);
  return coarse;
}
