import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const nav = vi.hoisted(() => ({ replace: vi.fn(), to: null as string | null }));
const api = vi.hoisted(() => ({
  fetchSubAccounts: vi.fn(), transfer: vi.fn(), fetchAssets: vi.fn(), fetchBalances: vi.fn(), fetchSubAccountBalances: vi.fn(),
}));
const session = vi.hoisted(() => ({ useSessionQuery: () => ({ data: { id: 1, email: "ann@x.dev" } }) }));
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: nav.replace }),
  useSearchParams: () => new URLSearchParams(nav.to ? `to=${nav.to}` : ""),
}));
vi.mock("../shared/api", async (orig) => ({ ...(await orig<object>()), ...api }));
vi.mock("@/features/auth/session", () => session);
const { Transfer } = await import("./Transfer");

const SUBS = [
  { id: 2, email: "ann+sub-a@x.dev", label: "arb bot", frozen: false, createdAt: "2026-09-01T00:00:00Z" },
  { id: 3, email: "ann+sub-b@x.dev", label: "grid bot", frozen: true, createdAt: "2026-09-02T00:00:00Z" },
];
const withClient = (ui: React.ReactNode) => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
};
beforeEach(() => {
  api.fetchSubAccounts.mockResolvedValue(SUBS);
  api.fetchAssets.mockResolvedValue([{ symbol: "USDT", name: "Tether", assetType: "STABLE", displayDecimals: 2 }, { symbol: "BTC", name: "Bitcoin", assetType: "COIN", displayDecimals: 5 }]);
  api.fetchBalances.mockResolvedValue([
    { asset: "USDT", available: "100.5", locked: "0", total: "100.5", version: 1 },
    { asset: "BTC", available: "0", locked: "0.5", total: "0.5", version: 1 },
  ]);
  api.fetchSubAccountBalances.mockResolvedValue([{ asset: "USDT", available: "20", locked: "0", total: "20", version: 1 }]);
  nav.to = null;
});
afterEach(() => vi.clearAllMocks());

describe("Transfer", () => {
  it("offers only unfrozen accounts, never the same one on both sides, and caps at the sender's balance", async () => {
    const user = userEvent.setup();
    nav.to = "2";
    withClient(<Transfer />);

    const from = await screen.findByRole("combobox", { name: "From" });
    const to = screen.getByRole("combobox", { name: "To" });
    const values = (select: HTMLElement) => within(select).getAllByRole<HTMLOptionElement>("option").map((o) => o.value);
    expect(values(from)).toEqual(["1", "2"]);
    expect(values(to)).toEqual(["2"]);
    expect(to).toHaveValue("2");
    await waitFor(() => expect(values(screen.getByRole("combobox", { name: "Asset" }))).toEqual(["USDT"]));

    await user.type(screen.getByRole("textbox"), "101");
    expect(screen.getByRole("button", { name: "Transfer" })).toBeDisabled();
    await user.click(screen.getByRole("button", { name: "Max" }));
    expect(screen.getByRole("textbox")).toHaveValue("100.5");
    api.transfer.mockResolvedValue({});
    await user.click(screen.getByRole("button", { name: "Transfer" }));

    await waitFor(() => expect(api.transfer).toHaveBeenCalled());
    const sent = api.transfer.mock.calls[0][0];
    expect(sent).toMatchObject({ fromUserId: 1, toUserId: 2, asset: "USDT", amount: "100.5" });
    expect(sent.transferId).toMatch(/^[0-9a-f-]{36}$/);
  });
});
