"use client";

import { QueryCache, QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useState } from "react";
import { BffError, BffUnreachableError } from "@/lib/bff/errors";
import { SESSION_KEY } from "@/features/auth/session";

export function makeQueryClient(): QueryClient {
  const client: QueryClient = new QueryClient({
    queryCache: new QueryCache({
      onError: (error, query) => {
        if (
          error instanceof BffError &&
          error.isUnauthenticated &&
          query.queryKey[0] !== SESSION_KEY[0]
        ) {
          client.invalidateQueries({ queryKey: SESSION_KEY });
        }
      },
    }),
    defaultOptions: {
      queries: {
        retry: (attempt, error) => {
          if (error instanceof BffUnreachableError) {
            return attempt < 2;
          }
          if (error instanceof BffError) {
            return error.status >= 500 && attempt < 2;
          }
          return false;
        },
        refetchOnWindowFocus: true,
        staleTime: 0,
      },
      mutations: {
        // Never automatic: a retried POST /bff/orders is a second order, and a timeout proves nothing.
        retry: false,
      },
    },
  });
  return client;
}

export function Providers({ children }: { children: React.ReactNode }) {
  const [queryClient] = useState(makeQueryClient);
  return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
}
