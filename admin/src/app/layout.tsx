import type { Metadata } from "next";
import "./globals.css";
import { EXCHANGE_NAME } from "@/lib/env";

export const metadata: Metadata = {
  title: { default: `${EXCHANGE_NAME} Admin`, template: `%s · ${EXCHANGE_NAME} Admin` },
  robots: { index: false, follow: false },
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" className="h-full" suppressHydrationWarning>
      <body className="min-h-full flex flex-col bg-bg text-text">
        <script
          dangerouslySetInnerHTML={{
            __html: "try{var t=localStorage.getItem('theme');if(t==='dark'||(!t&&matchMedia('(prefers-color-scheme: dark)').matches))document.documentElement.dataset.theme='dark'}catch(e){}",
          }}
        />
        {children}
      </body>
    </html>
  );
}
