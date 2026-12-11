"use client";

import Link from "next/link";
import { localePath } from "./locales";
import { useLocale } from "./index";

export function LocaleLink({ href, ...props }: React.ComponentProps<typeof Link> & { href: string }) {
  return <Link {...props} href={localePath(useLocale(), href)} />;
}
