/** Page error screen (Next.js error boundary). */
"use client";

import { SomethingWentWrongPage } from "@/components/ErrorPages";

/** GlobalError component (kaam upar file header me). */
export default function GlobalError({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  return <SomethingWentWrongPage error={error} reset={reset} />;
}
