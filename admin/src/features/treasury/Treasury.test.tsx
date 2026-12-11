import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ fetchTreasury: vi.fn(), fetchRevenue: vi.fn(), moveFees: vi.fn(), payOut: vi.fn() }));
vi.mock("@/lib/session", () => ({ useAdmin: () => ({ id: 1, email: "ops@x.dev", role: "OPERATOR" }) }));
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: vi.fn() }),
  usePathname: () => "/treasury",
  useSearchParams: () => new URLSearchParams(""),
}));
vi.mock("./api", async (orig) => ({ ...(await orig<object>()), ...api }));
const { Treasury } = await import("./Treasury");

const flow = (fees: number, rebates: number) => ({
  fees: String(fees), rebates: String(rebates), net: String(fees - rebates),
});
const USDT = {
  symbol: "USDT", name: "Tether", displayDecimals: 2,
  customerAvailable: "500", customerLocked: "100", customerTotal: "600", holders: 3,
  feeAccount: "7", treasuryAccount: "0",
  periods: { today: flow(3, 1), week: flow(21, 4), month: flow(90, 12), all: flow(400, 30) },
};
const BTC = { ...USDT, symbol: "BTC", name: "Bitcoin", displayDecimals: 5,
  periods: { today: flow(0, 0), week: flow(0, 0), month: flow(0, 0), all: flow(0, 0) } };

beforeEach(() => {
  api.fetchTreasury.mockResolvedValue({ assets: [BTC, USDT], sweptAt: "2026-09-23T14:05:00Z" });
  api.fetchRevenue.mockResolvedValue(Array.from({ length: 30 }, (_, i) => ({
    day: `2026-09-${String(i + 1).padStart(2, "0")}`, fees: i === 29 ? "3" : "1", rebates: "0",
  })));
});
afterEach(() => vi.clearAllMocks());

describe("Treasury", () => {
  it("moves fees to the treasury under a fresh id and the authenticator code, the amount opening at what the fee account holds", async () => {
    const user = userEvent.setup();
    api.moveFees.mockResolvedValue({ assets: [BTC, { ...USDT, feeAccount: "0", treasuryAccount: "7" }], sweptAt: "2026-09-23T14:05:00Z" });
    render(<Treasury />);

    const row = (await screen.findByText("USDT")).closest("tr")!;
    await user.click(within(row).getByRole("button", { name: "Move to treasury" }));
    expect(screen.getByLabelText("Amount (USDT)")).toHaveValue("7");
    await user.type(screen.getByLabelText("Reason"), "monthly");
    await user.type(screen.getByLabelText("Authenticator code"), "123456");
    await user.click(screen.getByRole("button", { name: "Move" }));

    expect(api.moveFees).toHaveBeenCalledWith({ id: expect.any(String), asset: "USDT", amount: "7", reason: "monthly" }, "123456");
  });

  it("pays a customer out of the treasury under a fresh id and the authenticator code", async () => {
    const user = userEvent.setup();
    api.fetchTreasury.mockResolvedValue({ assets: [BTC, { ...USDT, treasuryAccount: "50" }], sweptAt: "2026-09-23T14:05:00Z" });
    api.payOut.mockResolvedValue({ assets: [BTC, { ...USDT, treasuryAccount: "46" }], sweptAt: "2026-09-23T14:05:00Z" });
    render(<Treasury />);

    await user.click(await screen.findByRole("button", { name: "Pay a customer" }));
    await user.type(screen.getByLabelText("Customer (email or id)"), "ann@x.dev");
    await user.type(screen.getByLabelText("Amount"), "4");
    await user.type(screen.getByLabelText("Reason"), "outage credit");
    await user.type(screen.getByLabelText("Authenticator code"), "123456");
    await user.click(screen.getByRole("button", { name: "Pay" }));

    expect(api.payOut).toHaveBeenCalledWith(
      { id: expect.any(String), customer: "ann@x.dev", asset: "USDT", amount: "4", reason: "outage credit" }, "123456");
  });
});
