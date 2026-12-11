"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { useLocale } from "@/lib/i18n";
import { localePath } from "@/lib/i18n/locales";
import { currentNextPath } from "./nextPath";
import { useSessionQuery } from "./session";

export function RedirectIfSignedIn({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const locale = useLocale();
  const { data: user, isPending } = useSessionQuery();

  useEffect(() => {
    if (user) router.replace(localePath(locale, user.emailVerified ? currentNextPath() : "/verify-email"));
  }, [user, router, locale]);

  if (isPending || user) return null;
  return children;
}
