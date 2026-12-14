import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { listAddresses, placeOrder, reportPaymentResult, signOut } from "@/lib/api";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import type { PaymentMethod } from "@/lib/models/order";
import { OrderPage } from "./OrderPage";

const router = { push: vi.fn(), replace: vi.fn() };
const search = { current: "" };
vi.mock("next/navigation", () => ({ useRouter: () => router, useSearchParams: () => new URLSearchParams(search.current) }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

let fx: Fixture;
beforeEach(async () => {
  router.replace.mockClear();
  fx = await setup();
});
afterEach(teardown);

async function order(method: PaymentMethod) {
  const [address] = await listAddresses();
  return placeOrder({ lines: [{ productId: "p004", quantity: 2 }], addressId: address.id, paymentMethod: method });
}

describe("OrderPage", () => {
  it("COD: shows 'Đang kiểm tra tồn kho' first, never success, then the confirmation once the check ends", async () => {
    const o = await order("COD");
    render(<OrderPage code={o.code} />);
    expect(await screen.findByRole("heading", { name: "Đang kiểm tra tồn kho" })).toBeInTheDocument();
    expect(screen.queryByText(/Đặt hàng thành công/)).toBeNull();
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    expect(await screen.findByRole("heading", { name: "Đặt hàng thành công" }, { timeout: 3000 })).toBeInTheDocument();
    expect(screen.getByText("Bạn sẽ thanh toán khi nhận hàng")).toBeInTheDocument();
    expect(screen.getByTestId("order-total")).toHaveTextContent("898.000₫");
  });

  it("Mock Payment: after the check shows the pending-payment state with the hold time, never success", async () => {
    const o = await order("MOCK_PAYMENT");
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<OrderPage code={o.code} />);
    expect(await screen.findByRole("heading", { name: "Đơn hàng đang chờ thanh toán" })).toBeInTheDocument();
    expect(screen.getByText(/Hàng được giữ cho bạn đến 12\/12\/2026 10:15/)).toBeInTheDocument();
    expect(screen.queryByText(/Đặt hàng thành công/)).toBeNull();
  });

  it("moves on by itself when the payment result arrives", async () => {
    const o = await order("MOCK_PAYMENT");
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<OrderPage code={o.code} />);
    await screen.findByRole("heading", { name: "Đơn hàng đang chờ thanh toán" });
    await reportPaymentResult(o.code, "success");
    expect(await screen.findByRole("heading", { name: "Đặt hàng thành công" })).toBeInTheDocument();
    expect(screen.getByText("Thanh toán thành công — cảm ơn bạn")).toBeInTheDocument();
  });

  it("an unknown order code reads 'Không tìm thấy đơn hàng'", async () => {
    render(<OrderPage code="SS000000000000" />);
    expect(await screen.findByRole("heading", { name: "Không tìm thấy đơn hàng" })).toBeInTheDocument();
  });

  it("sends a signed-out visitor to sign in and back to the order", async () => {
    const o = await order("COD");
    await signOut();
    render(<OrderPage code={o.code} />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/dang-nhap?next=${encodeURIComponent(`/don-hang/${o.code}`)}`));
  });
});
