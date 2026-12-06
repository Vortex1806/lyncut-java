"use client";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useState } from "react";
import { Toaster } from "sonner";
import { ApiError } from "@/lib/api";
import { WakeBanner } from "./wake-banner";

export function Providers({ children }: { children: React.ReactNode }) {
  const [client] = useState(
    () =>
      new QueryClient({
        defaultOptions: {
          queries: {
            staleTime: 15_000,
            refetchOnWindowFocus: false,
            retry: (count, err) => {
              if (err instanceof ApiError) {
                if (err.code === "SERVER_ASLEEP") return count < 30;
                if (err.status >= 400 && err.status < 500) return false;
              }
              return count < 2;
            },
            retryDelay: (count, err) =>
              err instanceof ApiError && err.code === "SERVER_ASLEEP" ? 4000 : Math.min(1000 * 2 ** count, 8000),
          },
        },
      }),
  );

  return (
    <QueryClientProvider client={client}>
      {children}
      <WakeBanner />
      <Toaster
        theme="dark"
        position="bottom-right"
        toastOptions={{
          style: {
            background: "var(--color-raised)",
            border: "1px solid var(--color-line-strong)",
            color: "var(--color-text)",
          },
        }}
      />
    </QueryClientProvider>
  );
}
