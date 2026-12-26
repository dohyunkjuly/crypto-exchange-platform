import { describe, expect, it, vi } from "vitest";
import { makeQueryClient } from "./providers";
import { SESSION_KEY } from "@/features/auth/session";
import { BffError } from "@/lib/bff/errors";

describe("makeQueryClient", () => {
  const signedIn = { id: 1, email: "a@b.c", name: null, emailVerified: true, status: "ACTIVE" };

  async function runQueryThatFails(status: number) {
    const client = makeQueryClient();
    client.setQueryData(SESSION_KEY, signedIn);
    const spy = vi.spyOn(client, "invalidateQueries");
    await client
      .fetchQuery({
        queryKey: ["balances"],
        queryFn: () => Promise.reject(new BffError(10304, status, "no")),
        retry: false,
      })
      .catch(() => undefined);
    return spy;
  }

  it("invalidates the session when an unrelated query answers 401", async () => {
    const spy = await runQueryThatFails(401);
    expect(spy).toHaveBeenCalledWith({ queryKey: SESSION_KEY });
  });

  it("does not invalidate the session query from its own 401", async () => {
    const client = makeQueryClient();
    const spy = vi.spyOn(client, "invalidateQueries");
    await client
      .fetchQuery({
        queryKey: SESSION_KEY,
        queryFn: () => Promise.reject(new BffError(10304, 401, "no")),
        retry: false,
      })
      .catch(() => undefined);
    expect(spy).not.toHaveBeenCalled();
  });
});
