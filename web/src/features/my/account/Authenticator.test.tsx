import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ fetchMfa: vi.fn(), disableMfa: vi.fn() }));
vi.mock("../shared/api", async (orig) => ({ ...(await orig<object>()), ...api }));
const { Authenticator } = await import("./Authenticator");

const renderPage = () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  render(<QueryClientProvider client={client}><Authenticator /></QueryClientProvider>);
};
const ON = { enabled: true, recoveryCodesRemaining: 10, enabledAt: "2021-11-15T09:00:00Z" };
afterEach(() => { vi.clearAllMocks(); });

describe("Authenticator", () => {
  it("once on, offers delete only, and deleting asks for a current code in a pop-up", async () => {
    const user = userEvent.setup();
    api.fetchMfa.mockResolvedValue(ON);
    api.disableMfa.mockResolvedValue(undefined);
    renderPage();

    await user.click(await screen.findByRole("button", { name: "Remove authenticator" }));
    expect(screen.queryByRole("button", { name: /edit/i })).toBeNull();
    expect(screen.getByRole("dialog", { name: "Remove authenticator" })).toBeInTheDocument();
    await user.keyboard("654321");

    await waitFor(() => expect(api.disableMfa).toHaveBeenCalled());
    expect(api.disableMfa.mock.calls[0][0]).toBe("654321");
  });
});
