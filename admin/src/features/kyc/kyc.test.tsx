import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ fetchQueue: vi.fn(), approveKyc: vi.fn(), rejectKyc: vi.fn() }));
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: vi.fn() }), usePathname: () => "/kyc",
  useSearchParams: () => new URLSearchParams(""),
}));
vi.mock("./api", async (orig) => ({ ...(await orig<object>()), ...api }));
vi.mock("@/lib/session", () => ({ useAdmin: () => ({ id: 1, email: "ops@x.dev", role: "OPERATOR" }) }));
const { Kyc } = await import("./Kyc");

const submission = {
  user: { id: 7, email: "ann@x.dev", name: null, type: "PRIMARY", status: "ACTIVE", frozenReason: null, frozenWithMaster: false,
    kycLevel: "NONE", kycVerifiedUntil: null, mfaEnabled: true, emailVerified: true, createdAt: "2026-09-01T00:00:00Z" },
  status: "PENDING", level: "NONE", legalFirstName: "Ann", legalLastName: "Example", dateOfBirth: "1990-01-02",
  nationality: "KR", residenceCountry: "KR", submittedAt: "2026-09-02T00:00:00Z",
  reviewedAt: null, expiresAt: null, rejectionReason: null,
};

beforeEach(() => {
  api.fetchQueue.mockResolvedValue({ items: [submission], total: 1, page: 0, size: 25 });
});
afterEach(() => vi.clearAllMocks());

describe("KYC review", () => {
  it("approves only with the authenticator code", async () => {
    const u = userEvent.setup();
    api.approveKyc.mockResolvedValue({ ...submission, status: "APPROVED", level: "BASIC" });
    render(<Kyc />);

    const row = (await screen.findByText("ann@x.dev")).closest("tr")!;
    await u.click(within(row).getByRole("button", { name: "Approve" }));
    const dialog = screen.getByRole("dialog");
    const approve = within(dialog).getByRole("button", { name: "Approve" });
    expect(approve).toBeDisabled();
    await u.type(within(dialog).getByLabelText("Authenticator code"), "123456");
    await u.click(approve);

    expect(api.approveKyc).toHaveBeenCalledWith(7, "BASIC", expect.any(String), "123456");
  });

  it("a rejection needs a reason the customer will read, and the code", async () => {
    const u = userEvent.setup();
    api.rejectKyc.mockResolvedValue({ ...submission, status: "REJECTED" });
    render(<Kyc />);

    await u.click(within((await screen.findByText("ann@x.dev")).closest("tr")!).getByRole("button", { name: "Reject" }));
    const dialog = screen.getByRole("dialog");
    await u.type(within(dialog).getByLabelText("Authenticator code"), "654321");
    expect(within(dialog).getByRole("button", { name: "Reject" })).toBeDisabled();
    await u.type(within(dialog).getByLabelText(/Reason/), "Name does not match");
    await u.click(within(dialog).getByRole("button", { name: "Reject" }));

    expect(api.rejectKyc).toHaveBeenCalledWith(7, "Name does not match", "654321");
  });
});
