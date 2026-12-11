import { RequireSession } from "@/features/auth/RequireSession";
import { AuthShell } from "@/features/shell/AuthShell";
import type { Locale } from "@/lib/i18n/locales";

export default async function VerifyLayout({ children, params }: LayoutProps<"/[lang]">) {
  const { lang } = await params;
  return <AuthShell lang={lang as Locale}><RequireSession>{children}</RequireSession></AuthShell>;
}
