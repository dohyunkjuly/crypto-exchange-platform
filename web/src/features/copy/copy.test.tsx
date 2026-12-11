import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const nav = vi.hoisted(() => ({ replace: vi.fn() }));
const api = vi.hoisted(() => ({
  fetchLeaders: vi.fn(), fetchLeader: vi.fn(), fetchFollows: vi.fn(), fetchFollow: vi.fn(), fetchCopies: vi.fn(),
  fetchShares: vi.fn(), fetchLeaderTrades: vi.fn(),
  follow: vi.fn(), addFunds: vi.fn(), removeFunds: vi.fn(),
  fetchLead: vi.fn(), applyToLead: vi.fn(), withdrawLead: vi.fn(), stopLeading: vi.fn(), fetchLeadApiKeys: vi.fn(),
}));
const my = vi.hoisted(() => ({ fetchBalances: vi.fn(), fetchKyc: vi.fn(), fetchMfa: vi.fn() }));
const markets = vi.hoisted(() => ({ fetchSymbols: vi.fn() }));
const session = vi.hoisted(() => ({ status: "signedIn" as "signedIn" | "signedOut" }));
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace: nav.replace }), usePathname: () => "/en/copy" }));
vi.mock("./api", async (orig) => ({ ...(await orig<object>()), ...api }));
vi.mock("@/features/my/shared/api", async (orig) => ({ ...(await orig<object>()), ...my }));
vi.mock("@/features/markets/api", async (orig) => ({ ...(await orig<object>()), ...markets }));
vi.mock("@/features/auth/session", () => ({ useSession: () => ({ status: session.status, user: { id: 1 } }) }));
const { LeaderProfile } = await import("./LeaderProfile");
const { CopyAccount } = await import("./CopyAccount");
const { Lead } = await import("./Lead");

const TERMS = { quoteAsset: "USDT", minFixedRatioAmount: "100", minFixedAmount: "10", profitShareBps: 1000, maxCopies: 10, maxFollowers: 300, failureLimit: 5, leadMinBalance: "500" };
const MINA = { id: "L1", displayName: "Mina", bio: "trades the majors", followers: 12, accepting: true, profitShareBps: 1500, since: "2026-09-01T00:00:00Z", portfolioShown: true,
  stats: { days7: { return: "1.2", pnl: "80", maxDrawdown: "0.5" }, days30: { return: "12.34", pnl: "1250.5", maxDrawdown: "4.2" },
    days90: { return: null, pnl: null, maxDrawdown: null }, copySuccessRate: "97.5", fundsCopying: "25000",
    series: [{ day: "2026-09-29", value: "0" }, { day: "2026-09-30", value: "3" }, { day: "2026-10-01", value: "-1" }, { day: "2026-10-02", value: "12.34" }], asOf: "2026-10-02T00:30:00Z" } };
const PROFILE = { leader: MINA, terms: TERMS, leadingBalance: "12500.5",
  portfolio: { holdings: [{ asset: "USDT", amount: "9000", value: "9000" }, { asset: "BTC", amount: "0.05", value: "3000" }] } };
const TRADE = { time: "2026-10-02T09:30:00Z", symbol: "BTCUSDT", side: "BUY", price: "60000", quantity: "0.05", quoteQuantity: "3000" };
const FOLLOW = {
  id: "F1", leaderId: "L1", leaderName: "Mina", mode: "FIXED_RATIO", amountPerOrder: null, slippageCapBps: 50, status: "ACTIVE",
  closeReason: null, failuresInRow: 2, profitShareBps: 1000, realizedProfit: "48.5", sharedProfit: "4.85", value: "1000",
  createdAt: "2026-09-10T00:00:00Z", closedAt: null,
  holdings: [{ asset: "USDT", available: "400", locked: "0" }, { asset: "BTC", available: "0.01", locked: "0" }],
};
const withClient = (ui: React.ReactNode) => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
};
beforeEach(() => {
  session.status = "signedIn";
  api.fetchLeaders.mockResolvedValue({ leaders: [MINA], terms: TERMS });
  api.fetchLeader.mockResolvedValue(PROFILE);
  api.fetchFollows.mockResolvedValue([FOLLOW]);
  api.fetchFollow.mockResolvedValue({ follow: FOLLOW });
  api.fetchShares.mockResolvedValue([
    { id: "S1", trigger: "WEEKLY", due: "4.85", paid: "4.85", createdAt: "2026-09-14T00:05:00Z" },
  ]);
  api.fetchLeaderTrades.mockResolvedValue([TRADE]);
  api.fetchCopies.mockResolvedValue([
    { id: "C1", symbol: "BTCUSDT", side: "BUY", status: "FILLED", reason: null, orderId: "O1", closing: false, createdAt: "2026-09-11T10:00:00Z",
      filled: "0.002", averagePrice: "63250.5", total: "126.501" },
    { id: "C2", symbol: "ETHUSDT", side: "SELL", status: "SKIPPED", reason: "NOTHING_TO_SELL", orderId: null, closing: false, createdAt: "2026-09-11T11:00:00Z",
      filled: null, averagePrice: null, total: null },
  ]);
  api.follow.mockResolvedValue({ ...FOLLOW, id: "new-follow" });
  api.addFunds.mockResolvedValue(undefined);
  api.removeFunds.mockResolvedValue(undefined);
  api.applyToLead.mockResolvedValue({});
  api.withdrawLead.mockResolvedValue(undefined);
  api.stopLeading.mockResolvedValue({});
  my.fetchBalances.mockResolvedValue([{ asset: "USDT", available: "1000", locked: "0", total: "1000", version: 1 }]);
  my.fetchKyc.mockResolvedValue({ status: "APPROVED", level: "INTERMEDIATE", submittedAt: null, reviewedAt: null, expiresAt: null, rejectionReason: null });
  my.fetchMfa.mockResolvedValue({ enabled: true, recoveryCodesRemaining: 8, enabledAt: null });
  markets.fetchSymbols.mockResolvedValue([{ symbol: "ETHBTC", quoteAsset: "BTC" }, { symbol: "BTCUSDT", quoteAsset: "USDT" }]);
  api.fetchLeadApiKeys.mockResolvedValue([]);
  sessionStorage.clear();
});
afterEach(() => vi.clearAllMocks());

describe("Leader profile", () => {
  it("starts a fixed-ratio copy with the amount, under an id made once, and goes to the new account", async () => {
    const user = userEvent.setup();
    withClient(<LeaderProfile id="L1" />);
    await user.click(await screen.findByRole("button", { name: "Copy" }));
    const start = await screen.findByRole("button", { name: "Start copying" });
    expect(start).toBeDisabled();

    await user.type(screen.getByRole("textbox", { name: /^Amount \(USDT\)/ }), "50");
    expect(start).toBeDisabled();
    await user.clear(screen.getByRole("textbox", { name: /^Amount \(USDT\)/ }));
    await user.type(screen.getByRole("textbox", { name: /^Amount \(USDT\)/ }), "500");
    await user.click(start);

    await waitFor(() => expect(api.follow).toHaveBeenCalledTimes(1));
    const sent = api.follow.mock.calls[0][0];
    expect(sent).toMatchObject({ leaderId: "L1", mode: "FIXED_RATIO", amount: "500", slippageCapBps: 50 });
    expect(sent.followId).toMatch(/^[0-9a-f-]{36}$/);
    expect(sent).not.toHaveProperty("amountPerOrder");
    await waitFor(() => expect(nav.replace).toHaveBeenCalledWith("/en/copy/mine/new-follow"));
  });

  it("the follower sets their own max slippage, as a percentage within 0.1% to 5%", async () => {
    const user = userEvent.setup();
    withClient(<LeaderProfile id="L1" />);
    await user.click(await screen.findByRole("button", { name: "Copy" }));
    const start = await screen.findByRole("button", { name: "Start copying" });
    await user.type(screen.getByRole("textbox", { name: /^Amount \(USDT\)/ }), "500");
    const slippage = screen.getByRole("textbox", { name: /^Max slippage/ });
    expect(slippage).toHaveValue("0.5");

    await user.clear(slippage);
    await user.type(slippage, "8");
    expect(start).toBeDisabled();
    await user.clear(slippage);
    await user.type(slippage, "1.2");
    await user.click(start);
    await waitFor(() => expect(api.follow.mock.calls[0][0]).toMatchObject({ slippageCapBps: 120 }));
  });
});

describe("Copy account", () => {
  it("adds funds from the main account's balance and takes out from the copy account's, each under its own id", async () => {
    const user = userEvent.setup();
    withClient(<CopyAccount id="F1" />);
    await user.click(await screen.findByRole("button", { name: "Add funds" }));
    let dialog = screen.getByRole("dialog");
    await user.type(within(dialog).getByRole("textbox"), "100");
    await waitFor(() => expect(within(dialog).getByRole("button", { name: "Confirm" })).toBeEnabled());
    await user.click(within(dialog).getByRole("button", { name: "Confirm" }));
    await waitFor(() => expect(api.addFunds.mock.calls[0][0]).toMatchObject({ id: "F1", amount: "100" }));

    await user.click(screen.getByRole("button", { name: "Take out" }));
    dialog = screen.getByRole("dialog");
    await user.type(within(dialog).getByRole("textbox"), "400.00000001");
    expect(within(dialog).getByRole("button", { name: "Confirm" })).toBeDisabled();
    await user.clear(within(dialog).getByRole("textbox"));
    await user.type(within(dialog).getByRole("textbox"), "200");
    await user.click(within(dialog).getByRole("button", { name: "Confirm" }));
    await waitFor(() => expect(api.removeFunds.mock.calls[0][0]).toMatchObject({ id: "F1", amount: "200" }));
    expect(api.removeFunds.mock.calls[0][0].transferId).not.toBe(api.addFunds.mock.calls[0][0].transferId);
  });
});

describe("Lead", () => {
  const page = (lead: object | null) => ({ lead, quoteAsset: "USDT", minBalance: "500", maxBalance: "1000000" });
  const LEADING = { id: "L9", displayName: "Mina", bio: null, status: "ACTIVE", followers: 3, hasAccount: true, portfolioShown: true, earned: "120.5",
    holdings: [{ asset: "USDT", available: "800", locked: "0" }, { asset: "BTC", available: "0.5", locked: "0" }] };

  it("someone who never applied starts leading in one step: name, what they show, and what moves in", async () => {
    const user = userEvent.setup();
    api.fetchLead.mockResolvedValue(page(null));
    withClient(<Lead />);
    const start = await screen.findByRole("button", { name: "Start leading" });
    expect(start).toBeDisabled();
    await user.type(screen.getByRole("textbox", { name: "Display name" }), "  Mina K ");
    await user.type(screen.getByRole("textbox", { name: "About your trading" }), "swing");
    await user.type(screen.getByRole("textbox", { name: /^Start with \(USDT\)/ }), "400");
    expect(start).toBeDisabled();
    await user.clear(screen.getByRole("textbox", { name: /^Start with \(USDT\)/ }));
    await user.type(screen.getByRole("textbox", { name: /^Start with \(USDT\)/ }), "800");
    await user.click(screen.getByRole("checkbox"));
    await user.click(start);
    await waitFor(() => expect(api.applyToLead.mock.calls[0][0]).toMatchObject({ displayName: "Mina K", bio: "swing", showPortfolio: false, amount: "800" }));
    expect(api.applyToLead.mock.calls[0][0].transferId).toMatch(/[0-9a-f-]{36}/);
  });

  it("a leader takes out only what is above the minimum, in USDT, and stopping asks first", async () => {
    const user = userEvent.setup();
    api.fetchLead.mockResolvedValue(page(LEADING));
    withClient(<Lead />);

    await user.click(await screen.findByRole("button", { name: "Take out" }));
    const dialog = screen.getByRole("dialog");
    expect(within(dialog).queryByRole("combobox")).toBeNull();
    await user.type(within(dialog).getByRole("textbox"), "300.00000001");
    expect(within(dialog).getByRole("button", { name: "Confirm" })).toBeDisabled();
    await user.clear(within(dialog).getByRole("textbox"));
    await user.type(within(dialog).getByRole("textbox"), "300");
    await user.click(within(dialog).getByRole("button", { name: "Confirm" }));
    await waitFor(() => expect(api.withdrawLead.mock.calls[0][0]).toMatchObject({ asset: "USDT", amount: "300" }));

    await user.click(screen.getByRole("tab", { name: "Settings" }));
    await user.click(screen.getByRole("button", { name: "Stop leading" }));
    expect(api.stopLeading).not.toHaveBeenCalled();
    await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Confirm" }));
    await waitFor(() => expect(api.stopLeading).toHaveBeenCalled());
  });

  it("a leader staff stopped is told only that it is not available, and may take everything out", async () => {
    const user = userEvent.setup();
    api.fetchLead.mockResolvedValue(page({ ...LEADING, status: "UNAVAILABLE", followers: 0 }));
    withClient(<Lead />);
    const takeOut = await screen.findByRole("button", { name: "Take out" });
    expect(document.body.textContent).not.toMatch(/suspend|unavailable/i);
    expect(screen.queryByRole("button", { name: "Add funds" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Stop leading" })).toBeNull();

    await user.click(takeOut);
    const dialog = screen.getByRole("dialog");
    const amount = within(dialog).getByRole("textbox");
    const confirm = within(dialog).getByRole("button", { name: "Confirm" });
    await user.type(amount, "800");
    expect(confirm).toBeEnabled();
    await user.selectOptions(within(dialog).getByRole("combobox"), "BTC");
    await user.clear(amount);
    await user.type(amount, "0.5");
    expect(confirm).toBeEnabled();
    await user.type(amount, "1");
    expect(confirm).toBeDisabled();
  });
});
