"use client";

import { useRouter } from "next/navigation";
import { usePathname } from "next/navigation";
import { useEffect } from "react";
import { isUnauthenticated, useSessionQuery } from "./session";
import { useDescribe } from "@/components/ui/FormError";
import { useLocale, useT } from "@/lib/i18n";
import { localePath } from "@/lib/i18n/locales";

export function RequireSession({ children }: { children: React.ReactNode }) {
  const t = useT();
  const locale = useLocale();
  const describe = useDescribe();
  const router = useRouter();
  const pathname = usePathname();
  const { data: user, isPending, error } = useSessionQuery();

  const signedOut = !isPending && isUnauthenticated(error);
  const verifyPath = localePath(locale, "/verify-email");
  const needsVerification = !!user && !user.emailVerified && pathname !== verifyPath;

  useEffect(() => {
    if (signedOut) {
      router.replace(localePath(locale, `/login?next=${encodeURIComponent(pathname)}`));
    } else if (needsVerification) {
      router.replace(verifyPath);
    }
  }, [signedOut, needsVerification, verifyPath, pathname, router, locale]);

  if (user && !needsVerification) {
    return children;
  }

  if (!isPending && !signedOut) {
    return (
      <main className="m-auto max-w-sm p-8 text-center">
        <p role="alert" className="text-sm">
          {describe(error) ?? t("common.loadFailed")}
        </p>
      </main>
    );
  }

  return (
    <main className="m-auto p-8" aria-busy>
      <p className="text-sm text-muted">{t("common.loading")}</p>
    </main>
  );
}
