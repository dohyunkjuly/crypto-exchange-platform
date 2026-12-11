import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ fetchLeaders: vi.fn(), decideLeader: vi.fn(), setLeaderProfitShare: vi.fn() }));
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: vi.fn() }), usePathname: () => "/copy/leaders",
  useSearchParams: () => new URLSearchParams(""),
}));
vi.mock("./api", async (orig) => ({ ...(await orig<object>()), ...api }));
vi.mock("@/lib/session", () => ({ useAdmin: () => ({ id: 1, email: "ops@x.dev", role: "OPERATOR" }) }));
const { Leaders } = await import("./Leaders");

const leader = {
  id: "0b6f8a52-5d0e-4c58-9f0e-1c2d3e4f5a6b", userId: 7, email: "ann@x.dev", displayName: "Ann Trades", bio: "Majors only",
  status: "ACTIVE", followers: 3, leadUserId: 9, appliedAt: "2026-10-01T09:30:00Z", reviewedAt: null, reviewReason: null,
};
const page = (...items: object[]) => ({ items, total: items.length, page: 0, size: 25 });

beforeEach(() => {
  api.fetchLeaders.mockResolvedValue(page(leader));
});
afterEach(() => vi.clearAllMocks());

describe("Copy leaders", () => {
  it("suspends a leader only with a reason and the authenticator code", async () => {
    const u = userEvent.setup();
    api.decideLeader.mockResolvedValue({ ...leader, status: "SUSPENDED" });
    render(<Leaders />);

    const row = (await screen.findByText("ann@x.dev")).closest("tr")!;
    await u.click(within(row).getByRole("button", { name: "Suspend" }));
    const dialog = screen.getByRole("dialog");
    await u.type(within(dialog).getByLabelText("Authenticator code"), "654321");
    expect(within(dialog).getByRole("button", { name: "Suspend" })).toBeDisabled();
    await u.type(within(dialog).getByLabelText(/Reason/), "Wash trading");
    await u.click(within(dialog).getByRole("button", { name: "Suspend" }));

    expect(api.decideLeader).toHaveBeenCalledWith(leader.id, "suspend", "Wash trading", "654321");
  });

  it("gives a leader a profit share of their own with a code, and an empty field puts them back on the default", async () => {
    const u = userEvent.setup();
    api.fetchLeaders.mockResolvedValueOnce(page({ ...leader, status: "ACTIVE", profitShareBps: null }))
      .mockResolvedValue(page({ ...leader, status: "ACTIVE", profitShareBps: 1500 }));
    api.setLeaderProfitShare.mockResolvedValue({ ...leader, status: "ACTIVE", profitShareBps: 1500 });
    render(<Leaders />);

    const row = (await screen.findByText("Default")).closest("tr")!;
    await u.click(within(row).getByRole("button", { name: "Profit share" }));
    let dialog = screen.getByRole("dialog");
    await u.type(within(dialog).getByRole("textbox", { name: "Profit share" }), "15");
    expect(within(dialog).getByRole("button", { name: "Save" })).toBeDisabled();
    await u.type(within(dialog).getByLabelText("Authenticator code"), "123456");
    await u.click(within(dialog).getByRole("button", { name: "Save" }));
    expect(api.setLeaderProfitShare).toHaveBeenCalledWith(leader.id, 1500, "123456");

    await u.click(within((await screen.findByText("15%")).closest("tr")!).getByRole("button", { name: "Profit share" }));
    dialog = screen.getByRole("dialog");
    await u.clear(within(dialog).getByRole("textbox", { name: "Profit share" }));
    await u.type(within(dialog).getByLabelText("Authenticator code"), "654321");
    await u.click(within(dialog).getByRole("button", { name: "Save" }));
    expect(api.setLeaderProfitShare).toHaveBeenLastCalledWith(leader.id, null, "654321");
  });
});
