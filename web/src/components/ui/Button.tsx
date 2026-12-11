"use client";

import { useT } from "@/lib/i18n";

type Variant = "primary" | "secondary" | "ghost" | "up" | "down";
type Size = "sm" | "md" | "lg";

const styles: Record<Variant, string> = {
  primary: "bg-text text-bg hover:opacity-85",
  secondary: "bg-surface-raised text-text border border-border hover:border-border-strong",
  ghost: "text-muted hover:text-text",
  up: "bg-up text-white hover:opacity-90",
  down: "bg-down text-white hover:opacity-90",
};

const sizes: Record<Size, string> = {
  sm: "h-8 px-3",
  md: "h-10 px-4",
  lg: "h-11 px-4",
};

export function Button({
  variant = "primary",
  size = "md",
  pending,
  block,
  className = "",
  children,
  ...props
}: {
  variant?: Variant;
  size?: Size;
  pending?: boolean;
  block?: boolean;
} & React.ButtonHTMLAttributes<HTMLButtonElement>) {
  const t = useT();
  return (
    <button
      {...props}
      disabled={props.disabled || pending}
      aria-busy={pending || undefined}
      className={`inline-flex ${sizes[size]} items-center justify-center rounded-lg text-sm font-medium
        transition-[opacity,border-color] outline-none
        focus-visible:ring-2 focus-visible:ring-border-strong focus-visible:ring-offset-2 focus-visible:ring-offset-bg
        disabled:cursor-not-allowed disabled:opacity-50
        ${block ? "w-full" : ""} ${styles[variant]} ${className}`}
    >
      {pending ? t("common.working") : children}
    </button>
  );
}
