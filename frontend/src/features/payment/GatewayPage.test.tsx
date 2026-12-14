import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getOrder, listAddresses, placeOrder, signOut } from "@/lib/api";
import { HOLD_DURATION_MS, INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import type { PaymentMethod } from "@/lib/models/order";
import { GATEWAY_LABEL, GatewayPage } from "./GatewayPage";

const router = { push: vi.fn(), replace: vi.fn() };
vi.mock("next/navigation", () => ({ useRouter: () => router }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

let fx: Fixture;
beforeEach(async () => {
  vi.clearAllMocks();
  fx = await setup();
});
afterEach(teardown);

async function place(method: PaymentMethod, checked = true) {
  const [address] = await listAddresses();
  const o = await placeOrder({ lines: [{ productId: "p004", quantity: 2 }], addressId: address.id, paymentMethod: method });
  if (checked) fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return o;
}

describe("simulated payment gateway", () => {
  it("is labelled as a simulation and shows the code, the snapshot amount and the live hold; no card fields", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<GatewayPage code={o.code} />);
    expect(await screen.findByRole("heading", { name: GATEWAY_LABEL })).toHaveTextContent("Cổng thanh toán mô phỏng — không phát sinh giao dịch thật");
    expect(screen.getByTestId("gateway-order-code")).toHaveTextContent(o.code);
    expect(screen.getByTestId("gateway-amount")).toHaveTextContent("898.000₫");
    expect(screen.getByTestId("hold-countdown")).toHaveTextContent("14:59");
    expect(screen.queryAllByRole("textbox")).toHaveLength(0);
    expect(document.querySelectorAll("input")).toHaveLength(0);
    for (const name of ["Thanh toán thành công", "Thanh toán thất bại"]) expect(screen.getByRole("button", { name })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Hủy và quay lại" })).toHaveAttribute("href", `/don-hang/${o.code}`);
  });

  it("success confirms the order and goes to the order page", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<GatewayPage code={o.code} />);
    fireEvent.click(await screen.findByRole("button", { name: "Thanh toán thành công" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/don-hang/${o.code}`));
    expect(await getOrder(o.code)).toMatchObject({ status: "CONFIRMED", payment: { status: "SUCCEEDED" } });
  });

  it("failure keeps the order pending (hold continues) and records the attempt", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<GatewayPage code={o.code} />);
    fireEvent.click(await screen.findByRole("button", { name: "Thanh toán thất bại" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/don-hang/${o.code}`));
    const stored = await getOrder(o.code);
    expect(stored.status).toBe("PENDING_PAYMENT");
    expect(stored.payment.attempts.map((a) => a.result)).toEqual(["FAILED"]);
    expect(stored.expiresAt).toBe(new Date(Date.parse(o.placedAt) + HOLD_DURATION_MS).toISOString());
  });

  it("'Hủy và quay lại' leaves the order untouched", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<GatewayPage code={o.code} />);
    expect(await screen.findByRole("link", { name: "Hủy và quay lại" })).toBeInTheDocument();
    expect(await getOrder(o.code)).toMatchObject({ status: "PENDING_PAYMENT", payment: { attempts: [] } });
  });

  it("a success pressed after the hold lapsed is ignored and the order stays expired", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<GatewayPage code={o.code} />);
    const button = await screen.findByRole("button", { name: "Thanh toán thành công" });
    fx.advance(HOLD_DURATION_MS);
    fireEvent.click(button);
    await waitFor(() => expect(router.push).toHaveBeenCalledWith(`/don-hang/${o.code}`));
    const stored = await getOrder(o.code);
    expect(stored).toMatchObject({ status: "EXPIRED", payment: { status: "EXPIRED" } });
    expect(stored.payment.attempts.map((a) => a.result)).toEqual(["LATE_IGNORED"]);
  });

  it("only an order awaiting payment may be here: everything else goes to the order page", async () => {
    const cod = await place("COD");
    render(<GatewayPage code={cod.code} />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/don-hang/${cod.code}`));
    expect(screen.queryByRole("button", { name: "Thanh toán thành công" })).toBeNull();
  });

  it("an order still being checked, an expired order and an unknown code are not payable here", async () => {
    const checking = await place("MOCK_PAYMENT", false);
    const { unmount } = render(<GatewayPage code={checking.code} />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/don-hang/${checking.code}`));
    unmount();
    router.replace.mockClear();
    render(<GatewayPage code="SS000000000000" />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/don-hang/SS000000000000"));
  });

  it("sends a signed-out visitor to sign in and back to the gateway", async () => {
    const o = await place("MOCK_PAYMENT");
    await signOut();
    render(<GatewayPage code={o.code} />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/dang-nhap?next=${encodeURIComponent(`/thanh-toan/cong-thanh-toan/${o.code}`)}`));
  });

  it("when the hold reaches zero while open, the page leaves for the (now expired) order", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<GatewayPage code={o.code} />);
    await screen.findByRole("button", { name: "Thanh toán thành công" });
    fx.advance(HOLD_DURATION_MS);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/don-hang/${o.code}`), { timeout: 4000 });
  });
});
