import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => vi.fn());
vi.mock("@/lib/bff/client", () => ({ api }));

const { login } = await import("./api");

beforeEach(() => api.mockReset());

describe("login outcome", () => {
  it("reports a signed-in user when no factor is required", async () => {
    const user = { id: 1, email: "a@b.c", name: null, emailVerified: true, status: "ACTIVE" };
    api.mockResolvedValue({ mfaRequired: false, challengeToken: null, user });

    const outcome = await login("a@b.c", "correct-horse-battery");

    expect(outcome).toEqual({ mfaRequired: false, user });
  });

  it("reports a challenge, and no user, when a factor is required", async () => {
    api.mockResolvedValue({ mfaRequired: true, challengeToken: "tok", user: null });

    const outcome = await login("a@b.c", "correct-horse-battery");

    expect(outcome.mfaRequired).toBe(true);
    expect(outcome).not.toHaveProperty("user");
    expect(outcome).toEqual({ mfaRequired: true, challengeToken: "tok" });
  });

  it("throws rather than rendering a challenge form with no token to submit", async () => {
    api.mockResolvedValue({ mfaRequired: true, challengeToken: null, user: null });

    await expect(login("a@b.c", "pw")).rejects.toThrow(Error);
  });

  it("throws rather than claiming a session with no user", async () => {
    api.mockResolvedValue({ mfaRequired: false, challengeToken: null, user: null });

    await expect(login("a@b.c", "pw")).rejects.toThrow(Error);
  });
});
