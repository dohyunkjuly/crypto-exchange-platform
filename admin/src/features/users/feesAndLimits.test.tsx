import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ fetchOverrides: vi.fn(), setFee: vi.fn() }));
const markets = vi.hoisted(() => ({ fetchMarkets: vi.fn() }));
vi.mock("./overridesApi", async (orig) => ({ ...(await orig<object>()), ...api }));
vi.mock("../markets/api", async (orig) => ({ ...(await orig<object>()), ...markets }));
const { FeesAndLimits } = await import("./FeesAndLimits");

const grant = (over: Partial<Record<string, unknown>> = {}) => ({
  reason: "market maker agreement", expiresAt: null, effective: true, grantedBy: "ops@x.dev", updatedAt: "2026-09-01T00:00:00Z", ...over,
});
const overrides = (over: Partial<Record<string, unknown>> = {}) => ({
  fee: { makerFeeBps: 10, takerFeeBps: 10, source: "TIER", tierLevel: 0, tierName: "VIP 0", subAccount: false, override: null },
  orderLimit: { symbol: null, defaultOrders: 1000, defaultStops: 200, own: null },
  marketLimits: [],
  ...over,
});
const code = "123456";

beforeEach(() => {
  api.fetchOverrides.mockResolvedValue(overrides());
  markets.fetchMarkets.mockResolvedValue({ markets: [{ id: 1, symbol: "BTCUSDT" }, { id: 2, symbol: "ETHUSDT" }], assets: [], partitionCount: 8 });
});
afterEach(() => vi.clearAllMocks());

describe("Fees & limits", () => {
  it("sets a master's fee override with the authenticator code", async () => {
    const u = userEvent.setup();
    api.setFee.mockResolvedValue(overrides({ fee: { makerFeeBps: -1, takerFeeBps: 4, source: "OVERRIDE", tierLevel: null,
      tierName: null, subAccount: false, override: { makerFeeBps: -1, takerFeeBps: 4, ...grant() } } }));
    render(<FeesAndLimits userId={7} masterId={null} canAct />);

    await u.click(await screen.findByRole("button", { name: "Set override" }));
    const dialog = screen.getByRole("dialog");
    await u.type(within(dialog).getByRole("textbox", { name: "Maker fee" }), "-1");
    await u.type(within(dialog).getByRole("textbox", { name: "Taker fee" }), "4");
    await u.type(within(dialog).getByRole("textbox", { name: "Reason" }), "market maker agreement");
    await u.type(within(dialog).getByRole("textbox", { name: /authenticator/i }), code);
    await u.click(within(dialog).getByRole("button", { name: "Save" }));

    expect(api.setFee).toHaveBeenCalledWith(7, { makerFeeBps: -1, takerFeeBps: 4, reason: "market maker agreement", expiresAt: null }, code);
  });
});
