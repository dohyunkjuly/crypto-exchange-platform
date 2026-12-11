"use client";

import { useEffect, useRef, useState } from "react";
import { LocaleLink } from "@/lib/i18n/LocaleLink";

export function Menu({
  label, trigger, children, align = "right", openOn = "click", href, wide = false,
}: {
  label: string;
  trigger: (open: boolean) => React.ReactNode;
  children: (close: () => void) => React.ReactNode;
  align?: "left" | "right";
  openOn?: "click" | "hover";
  href?: string;
  wide?: boolean;
}) {
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const closeTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const close = () => setOpen(false);

  const cancelClose = () => { if (closeTimer.current) { clearTimeout(closeTimer.current); closeTimer.current = null; } };
  const scheduleClose = () => { cancelClose(); closeTimer.current = setTimeout(() => setOpen(false), 120); };
  useEffect(() => cancelClose, []);

  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => { if (!root.current?.contains(e.target as Node)) setOpen(false); };
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") setOpen(false); };
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    return () => { document.removeEventListener("mousedown", onDown); document.removeEventListener("keydown", onKey); };
  }, [open]);

  const hover = openOn === "hover";
  const triggerClass = "inline-flex h-9 min-w-9 items-center justify-center rounded-lg px-1.5 text-muted hover:bg-surface-raised hover:text-text aria-expanded:text-text";
  const a11y = { "aria-label": label, "aria-haspopup": "menu" as const, "aria-expanded": open };

  return (
    <div
      ref={root}
      className="relative"
      onMouseEnter={hover ? () => { cancelClose(); setOpen(true); } : undefined}
      onMouseLeave={hover ? scheduleClose : undefined}
      onFocus={hover ? () => { cancelClose(); setOpen(true); } : undefined}
      onBlur={hover ? () => setTimeout(() => { if (!root.current?.contains(document.activeElement)) scheduleClose(); }, 0) : undefined}
    >
      {hover && href ? (
        <LocaleLink href={href} {...a11y} className={triggerClass}>{trigger(open)}</LocaleLink>
      ) : (
        <button type="button" onClick={() => setOpen((o) => !o)} {...a11y} className={triggerClass}>{trigger(open)}</button>
      )}
      {open && (
        <div className={`absolute top-full z-20 pt-1 ${align === "right" ? "right-0" : "left-0"}`}>
          <div role="menu" className={`overflow-hidden rounded-lg border border-border bg-surface py-1.5 shadow-lg ${wide ? "w-[min(20rem,calc(100vw-1.5rem))]" : "min-w-52"}`}>
            {children(close)}
          </div>
        </div>
      )}
    </div>
  );
}

export function MenuItem({
  onSelect, children, role = "menuitem", checked, tone = "text", icon, trailing, nested = false, ...rest
}: {
  onSelect: () => void; children: React.ReactNode;
  role?: "menuitem" | "menuitemradio"; checked?: boolean; tone?: "text" | "muted" | "danger";
  icon?: React.ReactNode;
  trailing?: React.ReactNode;
  nested?: boolean;
} & React.AriaAttributes) {
  const color = tone === "danger" ? "text-danger" : tone === "muted" ? "text-muted" : "text-text";
  const big = icon || trailing || nested;
  return (
    <button type="button" role={role} aria-checked={role === "menuitemradio" ? checked : undefined} onClick={onSelect}
            {...rest}
            className={`flex w-full items-center gap-3 text-left hover:bg-surface-raised
              ${big ? "px-3 py-2.5 text-base" : "justify-between gap-6 px-3 py-2 text-sm"}
              ${nested ? "pl-12 text-muted hover:text-text" : ""} ${color}`}>
      {icon}
      <span className="flex-1">{children}</span>
      {trailing}
    </button>
  );
}

export function MenuDivider() {
  return <div role="separator" className="my-1 border-t border-border" />;
}
