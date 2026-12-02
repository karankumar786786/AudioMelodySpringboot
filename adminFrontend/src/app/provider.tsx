/** App providers (React Query, auth, toast, confirm, audio). */
"use client";

import { QueryClientProvider } from "@tanstack/react-query";
import type React from "react";
import { useState } from "react";
import { ConfirmProvider } from "@/components/feedback/ConfirmProvider";
import { ToastProvider } from "@/components/feedback/ToastProvider";
import { AudioProvider } from "@/lib/audio-context";
import { AuthProvider } from "@/lib/auth-context";
import { createQueryClient } from "@/lib/query/client";

/** Provider component (kaam upar file header me). */
function Provider({ children }: { children: React.ReactNode }) {
  // Har browser session ka ek client; zaroorat pe banta hai taaki requests ke beech share na ho.
  const [queryClient] = useState(createQueryClient);

  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <ToastProvider>
          <ConfirmProvider>
            <AudioProvider>{children}</AudioProvider>
          </ConfirmProvider>
        </ToastProvider>
      </AuthProvider>
    </QueryClientProvider>
  );
}

export default Provider;
