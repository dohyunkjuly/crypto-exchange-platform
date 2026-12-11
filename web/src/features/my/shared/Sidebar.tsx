"use client";

import { usePathname } from "next/navigation";
import { useState } from "react";
import { NavIcon, type NavIconName } from "@/components/ui/NavIcon";
import { useLocale, useT } from "@/lib/i18n";
import { LocaleLink } from "@/lib/i18n/LocaleLink";
import { localePath } from "@/lib/i18n/locales";
import { GROUPS, TOP, isPrefixOfAnother, type NavGroup, type NavItem } from "./nav";

export function Sidebar() {
  const t = useT();
  const locale = useLocale();
  const pathname = usePathname();
  const active = (href: string, exact = false) =>
    pathname === localePath(locale, href) || (!exact && pathname.startsWith(`${localePath(locale, href)}/`));
  const isExact = isPrefixOfAnother;

  const link = (item: NavItem, nested = false, icon?: NavIconName) => {
    const lit = active(item.href, isExact(item));
    return (
      <LocaleLink
        key={item.href}
        href={item.href}
        aria-current={lit ? "page" : undefined}
        className={`flex items-center gap-3 whitespace-nowrap rounded-lg py-2 pr-3 text-base ${nested ? "pl-12" : "pl-3"} ${lit ? "bg-surface-raised text-text" : "text-muted hover:text-text"}`}
      >
        {icon && <NavIcon name={icon} />}
        {t(item.key)}
      </LocaleLink>
    );
  };

  const here = [...TOP, ...GROUPS.flatMap((g) => g.items)].find((i) => active(i.href, isExact(i)));
  const list = (close?: () => void) => (
    <>
      {TOP.map((i) => link(i, false, i.icon))}
      {GROUPS.map((g) => (
        <Section key={g.id} group={g} inside={g.items.some((i) => active(i.href))} link={link} onChoose={close} />
      ))}
    </>
  );

  return (
    <nav aria-label={t("menu.account")} className="lg:w-56 lg:shrink-0">
      <MobileMenu here={here ? t(here.key) : t("menu.account")}>
        {(close) => <div className="flex flex-col [&_a]:py-3 [&_button]:py-3" onClick={close}>{list(close)}</div>}
      </MobileMenu>

      <div className="hidden flex-col gap-1 lg:flex">{list()}</div>
    </nav>
  );
}

function MobileMenu({ here, children }: { here: string; children: (close: () => void) => React.ReactNode }) {
  const [open, setOpen] = useState(false);
  return (
    <div className="-mx-3 border-b border-border sm:-mx-6 lg:hidden">
      <button type="button" onClick={() => setOpen((o) => !o)} aria-expanded={open} aria-controls="account-menu"
              className="flex w-full items-center justify-between gap-3 px-3 py-4 text-base font-medium sm:px-6">
        {here}
        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden
             className={`text-muted transition-transform ${open ? "rotate-180" : ""}`}>
          <path d="M6 9l6 6 6-6" />
        </svg>
      </button>
      {open && (
        <div id="account-menu" className="border-t border-border px-1 py-2 sm:px-4">
          {children(() => setOpen(false))}
        </div>
      )}
    </div>
  );
}

function Section({ group, inside, link, onChoose }: {
  group: NavGroup; inside: boolean; link: (item: NavItem, nested?: boolean, icon?: NavIconName) => React.ReactNode;
  onChoose?: () => void;
}) {
  const t = useT();
  const [pinned, setPinned] = useState<boolean | null>(null);
  const open = pinned ?? inside;
  const id = `nav-${group.id}`;
  return (
    <>
      <button
        type="button"
        onClick={(e) => { e.stopPropagation(); setPinned(!open); }}
        aria-expanded={open}
        aria-controls={id}
        className={`flex items-center gap-3 rounded-lg py-2 pl-3 pr-3 text-base ${inside ? "text-text" : "text-muted hover:text-text"}`}
      >
        <NavIcon name={group.icon} />
        {t(group.key)}
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden
             className={`ml-auto transition-transform ${open ? "rotate-180" : ""}`}>
          <path d="M6 9l6 6 6-6" />
        </svg>
      </button>
      {open && (
        <div id={id} className="flex flex-col gap-1" onClick={onChoose}>
          {group.items.map((i) => link(i, true))}
        </div>
      )}
    </>
  );
}
