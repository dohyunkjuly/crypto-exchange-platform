"use client";

import { queryOptions, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { fetchMe, logout, logoutEverywhere, type User } from "./api";
import { BffError } from "@/lib/bff/errors";

export const SESSION_KEY = ["session"] as const;

export const sessionQueryOptions = queryOptions({
  queryKey: SESSION_KEY,
  queryFn: ({ signal }) => fetchMe(signal),
  retry: false,
  staleTime: 30_000,
});

export type Session =
  | { status: "loading" }
  | { status: "signedIn"; user: User }
  | { status: "signedOut" };

export function useSession(): Session {
  const query = useQuery(sessionQueryOptions);
  if (query.isPending) {
    return { status: "loading" };
  }
  if (query.data) {
    return { status: "signedIn", user: query.data };
  }
  return { status: "signedOut" };
}

export function useSessionQuery() {
  return useQuery(sessionQueryOptions);
}

export function isUnauthenticated(error: unknown): boolean {
  return error instanceof BffError && error.isUnauthenticated;
}

/** Empties the whole cache so the next user sees none of it. */
export function useLogout() {
  const queryClient = useQueryClient();
  return useMutation({ mutationFn: logout, onSettled: () => queryClient.clear() });
}

export function useLogoutEverywhere() {
  const queryClient = useQueryClient();
  return useMutation({ mutationFn: logoutEverywhere, onSettled: () => queryClient.clear() });
}
