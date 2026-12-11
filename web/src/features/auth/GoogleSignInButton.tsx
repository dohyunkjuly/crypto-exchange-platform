"use client";

import Script from "next/script";
import { useEffect, useRef, useState } from "react";
import { GOOGLE_CLIENT_ID } from "@/lib/env";
import { signInWithGoogle, type LoginOutcome } from "./api";
import { FormError } from "@/components/ui/FormError";
import { useLocale, useT } from "@/lib/i18n";

const GIS_SRC = "https://accounts.google.com/gsi/client";

export function GoogleSignInButton({
  onOutcome,
  text = "continue_with",
}: {
  onOutcome: (outcome: LoginOutcome) => void;
  text?: "signin_with" | "signup_with" | "continue_with";
}) {
  const locale = useLocale();
  const slot = useRef<HTMLDivElement>(null);
  const [ready, setReady] = useState(() => typeof window !== "undefined" && !!window.google);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    if (!ready || !GOOGLE_CLIENT_ID || !slot.current || !window.google) return;
    window.google.accounts.id.initialize({
      client_id: GOOGLE_CLIENT_ID,
      callback: ({ credential }) =>
        signInWithGoogle(credential).then(onOutcome, setError),
    });
    window.google.accounts.id.renderButton(slot.current, {
      theme: "outline",
      size: "large",
      shape: "rectangular",
      text,
      width: Math.min(slot.current.clientWidth, 400),
      logo_alignment: "center",
      locale,
    });
  }, [ready, onOutcome, text, locale]);

  if (!GOOGLE_CLIENT_ID) return null;

  return (
    <div className="flex flex-col gap-6">
      <Divider />
      <Script src={GIS_SRC} strategy="afterInteractive" onLoad={() => setReady(true)} />
      <div ref={slot} className="flex h-10 justify-center overflow-hidden rounded-lg" />
      <FormError error={error} />
    </div>
  );
}

function Divider() {
  const t = useT();
  return (
    <div className="flex items-center gap-3 text-xs text-dim">
      <span className="h-px flex-1 bg-border" />
      {t("common.or")}
      <span className="h-px flex-1 bg-border" />
    </div>
  );
}
