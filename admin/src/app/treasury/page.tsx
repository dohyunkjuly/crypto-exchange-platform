import type { Metadata } from "next";
import { Suspense } from "react";
import { Shell } from "@/components/Shell";
import { Treasury } from "@/features/treasury/Treasury";

export const metadata: Metadata = { title: "Treasury" };

export default function TreasuryPage() {
  return (
    <Shell title="Treasury">
      <Suspense>
        <Treasury />
      </Suspense>
    </Shell>
  );
}
