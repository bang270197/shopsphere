import { render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { listAddresses, placeOrder } from "@/lib/api";
import { setup, teardown } from "@/lib/api/testkit";
import type { Order, OrderStatus, PaymentMethod, PaymentStatus } from "@/lib/models/order";
import { OrderView } from "./OrderView";
import { RAW_CODES, generalStatus } from "./orderTestKit";
import { paymentDisplay } from "./paymentDisplay";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

const STATUSES: OrderStatus[] = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"];
const PAYMENTS: PaymentStatus[] = ["PENDING", "SUCCEEDED", "EXPIRED", "REFUNDED", "PARTIALLY_REFUNDED"];
const METHODS: PaymentMethod[] = ["COD", "MOCK_PAYMENT"];
let base: Order;
beforeEach(async () => {
  await setup();
  const [address] = await listAddresses();
  base = await placeOrder({ lines: [{ productId: "p004", quantity: 2 }, { productId: "p022", variantSku: "LAV-00022-02", quantity: 1 }], addressId: address.id, paymentMethod: "COD" });
});
afterEach(teardown);

function order(status: OrderStatus, payment: PaymentStatus, method: PaymentMethod, extra: Partial<Order> = {}): Order {
  return {
    ...base,
    status,
    ...extra,
    payment: { ...base.payment, method, status: payment, attempts: [{ at: base.placedAt, result: "FAILED" }, { at: base.placedAt, result: "LATE_IGNORED" }] },
    expiresAt: status === "PENDING_PAYMENT" ? base.placedAt : undefined,
    shortages: status === "REJECTED_OUT_OF_STOCK" ? [{ productId: "p010", name: "Ấm siêu tốc", requested: 3, available: 1 }] : undefined,
    expiredReason: status === "EXPIRED" ? "HOLD_LAPSED" : undefined,
  };
}

describe("OrderView", () => {
  it("never shows a raw enum code, for every order status x payment status x method", () => {
    for (const status of STATUSES) {
      for (const payment of PAYMENTS) {
        for (const method of METHODS) {
          const { container, unmount } = render(<OrderView order={order(status, payment, method)} />);
          const text = container.textContent ?? "";
          expect(text, `${status}/${payment}/${method}`).not.toMatch(RAW_CODES);
          unmount();
        }
      }
    }
  });

  it("always shows order status and payment status separately, each under its own heading", () => {
    render(<OrderView order={order("CONFIRMED", "PENDING", "COD")} />);
    const orderStatus = generalStatus("Trạng thái đơn hàng");
    const paymentStatus = generalStatus("Trạng thái thanh toán");
    expect(orderStatus).not.toBe(paymentStatus);
    expect(within(orderStatus).getByText("Đã xác nhận")).toBeInTheDocument();
    expect(within(orderStatus).queryByText("Chờ thanh toán")).toBeNull();
    expect(within(paymentStatus).getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(within(paymentStatus).queryByText("Đã xác nhận")).toBeNull();
  });

  it("a COD order stays CONFIRMED with payment Chờ thanh toán and says the customer pays on delivery", () => {
    render(<OrderView order={order("CONFIRMED", "PENDING", "COD")} />);
    expect(screen.getByRole("heading", { name: "Đặt hàng thành công" })).toBeInTheDocument();
    expect(screen.getByText("Bạn sẽ thanh toán khi nhận hàng")).toBeInTheDocument();
    expect(screen.getByText("Thanh toán khi nhận hàng (COD)")).toBeInTheDocument();
  });

  it("a paid Mock Payment order says the payment succeeded", () => {
    render(<OrderView order={order("CONFIRMED", "SUCCEEDED", "MOCK_PAYMENT")} />);
    expect(screen.getByRole("heading", { name: "Đặt hàng thành công" })).toBeInTheDocument();
    expect(screen.getByText("Thanh toán thành công — cảm ơn bạn")).toBeInTheDocument();
    expect(screen.queryByText("Bạn sẽ thanh toán khi nhận hàng")).toBeNull();
  });

  it("says 'Đặt hàng thành công' only for a confirmed order, never before; later states have their own headline", () => {
    for (const status of STATUSES) {
      const { unmount } = render(<OrderView order={order(status, "PENDING", status === "PENDING_PAYMENT" ? "MOCK_PAYMENT" : "COD")} />);
      expect(screen.queryByText(/Đặt hàng thành công/) !== null, status).toBe(status === "CONFIRMED");
      unmount();
    }
  });

  it("PENDING_INVENTORY says it is checking stock, not that the order succeeded", () => {
    render(<OrderView order={order("PENDING_INVENTORY", "PENDING", "COD")} />);
    expect(screen.getByRole("heading", { name: "Đang kiểm tra tồn kho" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: /thành công/ })).toBeNull();
    expect(screen.queryByText(/Đặt hàng thành công/)).toBeNull();
  });

  it("PENDING_PAYMENT says it is waiting for payment and that the order is not confirmed yet", () => {
    render(<OrderView order={order("PENDING_PAYMENT", "PENDING", "MOCK_PAYMENT")} />);
    expect(screen.getByRole("heading", { name: "Đơn hàng đang chờ thanh toán" })).toBeInTheDocument();
    expect(screen.getByText(/Đơn hàng chỉ được xác nhận sau khi thanh toán thành công/)).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: /thành công/ })).toBeNull();
    expect(screen.getAllByText("Chờ thanh toán").length).toBeGreaterThan(0);
  });

  it("shows 'Không phát sinh thanh toán' for cancelled and rejected orders that were never paid, but not when money moved", () => {
    expect(paymentDisplay(order("CANCELLED", "PENDING", "COD"))).toEqual({ kind: "none" });
    expect(paymentDisplay(order("REJECTED_OUT_OF_STOCK", "PENDING", "COD"))).toEqual({ kind: "none" });
    expect(paymentDisplay(order("CANCELLED", "REFUNDED", "MOCK_PAYMENT"))).toEqual({ kind: "status", status: "REFUNDED" });
    expect(paymentDisplay(order("EXPIRED", "EXPIRED", "MOCK_PAYMENT"))).toEqual({ kind: "status", status: "EXPIRED" });
    render(<OrderView order={order("CANCELLED", "PENDING", "COD")} />);
    const paymentCard = screen.getByRole("heading", { name: "Thông tin thanh toán" }).closest("section")!;
    expect(within(paymentCard).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
    expect(within(paymentCard).queryByText("Chờ thanh toán")).toBeNull();
    expect(within(generalStatus("Trạng thái thanh toán")).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
  });

  it("an expired order says the hold lapsed; no success or payment call to action", () => {
    render(<OrderView order={order("EXPIRED", "EXPIRED", "MOCK_PAYMENT")} />);
    expect(screen.getByRole("heading", { name: "Đơn hàng đã hết hạn" })).toBeInTheDocument();
    expect(screen.getByText("Thanh toán đã hết hạn. Hàng đã được nhả về kho.")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: /thành công/ })).toBeNull();
    expect(screen.queryByRole("link", { name: /Thanh toán/ })).toBeNull();
    expect(screen.getAllByText("Thanh toán hết hạn").length).toBeGreaterThan(0);
  });

  it("a rejected order gives a clear reason per line: requested vs available", () => {
    render(<OrderView order={order("REJECTED_OUT_OF_STOCK", "PENDING", "COD")} />);
    expect(screen.getByRole("heading", { name: "Không thể đặt hàng do không đủ tồn kho" })).toBeInTheDocument();
    const row = screen.getByTestId("shortage-row");
    expect(within(row).getByText("Ấm siêu tốc")).toBeInTheDocument();
    expect(within(row).getAllByRole("cell").map((c) => c.textContent)).toEqual(["3", "1"]);
    expect(screen.getByRole("columnheader", { name: "Bạn yêu cầu" })).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "Hiện có" })).toBeInTheDocument();
  });

  it("renders the stored snapshot, not a recalculation: stored prices and totals appear as stored", () => {
    const stored = order("CONFIRMED", "PENDING", "COD", {
      lines: base.lines.map((l, i) => (i === 0 ? { ...l, listPrice: 111000, salePriceApplied: undefined, unitPrice: 111000, quantity: 3, lineTotal: 333000 } : l)),
      subtotal: 672000,
      shippingFee: 0,
      total: 672000,
    });
    render(<OrderView order={stored} />);
    const lines = screen.getAllByTestId("order-line");
    expect(within(lines[0]).getByText("111.000₫")).toBeInTheDocument();
    expect(within(lines[0]).getByTestId("order-line-total")).toHaveTextContent("333.000₫");
    expect(screen.getByTestId("order-total")).toHaveTextContent("672.000₫");
    expect(screen.getByTestId("receipt-subtotal")).toHaveTextContent("672.000₫");
  });

  it("lists the delivery address snapshot, order code, placed time and the allowed actions", () => {
    render(<OrderView order={order("CONFIRMED", "PENDING", "COD")} />);
    expect(screen.getByTestId("order-code")).toHaveTextContent(base.code);
    expect(screen.getByText(base.shippingAddress.fullAddress)).toBeInTheDocument();
    expect(within(screen.getByRole("region", { name: "Thông tin chung" })).getByText(/12\/12\/2026 10:00/)).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Tiếp tục mua sắm" })).toBeNull();
    expect(screen.getByRole("link", { name: "Quay lại danh sách đơn hàng" })).toHaveAttribute("href", "/don-hang");
    expect(screen.getByRole("link", { name: "Theo dõi đơn hàng" })).toHaveAttribute("href", `/don-hang/${base.code}/theo-doi`);
    expect(screen.getByRole("button", { name: "Hủy đơn hàng" })).toBeInTheDocument();
  });

  it("shows each line's unit price, quantity, SKU and line total, and the receipt breakdown", () => {
    render(<OrderView order={order("CONFIRMED", "PENDING", "COD")} />);
    const lines = screen.getAllByTestId("order-line");
    expect(lines).toHaveLength(2);
    expect(within(lines[0]).getByText("449.000₫")).toBeInTheDocument();
    expect(within(lines[0]).getByText("× 2")).toBeInTheDocument();
    expect(within(lines[0]).getByTestId("order-line-total")).toHaveTextContent("898.000₫");
    expect(within(lines[1]).getByText(/Mã SKU: LAV-00022-02/)).toBeInTheDocument();
    expect(screen.getByTestId("receipt-subtotal")).toHaveTextContent("1.237.000₫");
    expect(screen.getByTestId("receipt-shipping")).toHaveTextContent("Miễn phí");
  });
});
