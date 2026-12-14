import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { FORBIDDEN_FEATURES, RAW_CODES } from "@/features/order/orderTestKit";
import { OrderPage } from "@/features/order/OrderPage";
import { TrackingPage } from "@/features/order/TrackingPage";
import { listAddresses } from "@/lib/api/identity";
import { readDb, writeDb } from "@/lib/api/mockDb";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { advanceOrder, cancelOrder, getOrder, placeOrder, reportPaymentResult } from "@/lib/api/orders";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "@/lib/api/testkit";
import type { Order, PaymentMethod } from "@/lib/models/order";
import { AdminOrderDetailPage } from "./AdminOrderDetailPage";

const search = { current: new URLSearchParams() };
vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => pathnameRef.current, useSearchParams: () => search.current }));
vi.mock("next/link", () => ({
  default: ({ href, children, replace: _r, scroll: _s, ...rest }: { href: string; children: React.ReactNode; replace?: boolean; scroll?: boolean }) => {
    void _r;
    void _s;
    return (
      <a href={href} {...rest}>
        {children}
      </a>
    );
  },
}));
vi.mock("next/image", () => ({ default: () => null }));

const LONG = { timeout: 4000 };
const ADMIN = "Lê Hoàng Nam";
let fx: Fixture;
beforeEach(async () => {
  resetRouter("/admin/don-hang");
  search.current = new URLSearchParams();
  fx = await setup();
});
afterEach(teardown);

async function place(method: PaymentMethod = "COD"): Promise<Order> {
  const [address] = await listAddresses();
  const o = await placeOrder({ lines: [{ productId: "p004", quantity: 2 }, { productId: "p022", variantSku: "LAV-00022-02", quantity: 1 }], addressId: address.id, paymentMethod: method });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return getOrder(o.code);
}
async function open(code: string, as: "admin" | "staff" = "admin") {
  await (as === "admin" ? signInAsAdmin() : signInAsStaff());
  render(<AdminOrderDetailPage code={code} />);
  await screen.findByRole("heading", { level: 1 }, LONG);
}
const card = (name: string) => screen.getByRole("region", { name });
const orderBadge = () => within(screen.getByTestId("order-status"));
const paymentBadge = () => within(screen.getByTestId("payment-status"));
const button = (name: string) => screen.queryByRole("button", { name });
function restrictStaff(...permissions: string[]) {
  const db = structuredClone(readDb());
  db.staff.find((s) => s.email === "thuha@shopsphere.vn")!.permissions = permissions as never;
  writeDb(db);
}

describe("reading an order", () => {
  it("shows the code, both statuses in separate labelled slots, customer, address snapshot, lines and totals", async () => {
    const o = await place();
    await open(o.code);
    expect(screen.getByTestId("order-code")).toHaveTextContent(o.code);
    expect(screen.getAllByRole("heading", { level: 1 })).toHaveLength(1);
    expect(screen.getByText("Trạng thái đơn hàng", { selector: "dt" })).toBeInTheDocument();
    expect(screen.getByText("Trạng thái thanh toán", { selector: "dt" })).toBeInTheDocument();
    expect(orderBadge().getByText("Đã xác nhận")).toBeInTheDocument();
    expect(paymentBadge().getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(orderBadge().queryByText("Chờ thanh toán")).not.toBeInTheDocument();
    expect(within(card("Khách hàng")).getByText("Nguyễn Minh Anh")).toBeInTheDocument();
    expect(within(card("Khách hàng")).getByText("minhanh@example.vn")).toBeInTheDocument();
    const a = o.shippingAddress;
    expect(within(card("Giao đến")).getByText(new RegExp(a.fullAddress.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")))).toBeInTheDocument();
    const lines = screen.getAllByTestId("order-line");
    expect(lines).toHaveLength(2);
    expect(within(lines[1]).getByText(/Mã SKU: LAV-00022-02/)).toBeInTheDocument();
    expect(within(lines[0]).getByText(/× 2/)).toBeInTheDocument();
    expect(screen.getByTestId("order-total")).toHaveTextContent(/₫/);
  });

  it("COD says it is waiting for the cash; attempts and refunds are empty; reservation is 'Đang giữ hàng'", async () => {
    const o = await place();
    await open(o.code);
    expect(screen.getByTestId("collection-note")).toHaveTextContent("Chờ thu tiền khi giao hàng");
    expect(screen.getByText("Chưa có lần thanh toán nào.")).toBeInTheDocument();
    expect(screen.getByText("Chưa có khoản hoàn tiền nào.")).toBeInTheDocument();
    expect(screen.getByTestId("reservation")).toHaveTextContent("Đang giữ hàng");
    expect(screen.getByTestId("payment-method")).toHaveTextContent("Thanh toán khi nhận hàng (COD)");
  });

  it("payment tracking for Mock Payment lists the attempts with their results and times", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "failure");
    fx.advance(1000);
    await reportPaymentResult(o.code, "success");
    await open(o.code);
    const attempts = within(screen.getByTestId("attempts")).getAllByRole("listitem");
    expect(attempts.map((li) => li.textContent)).toEqual([expect.stringMatching(/^Không thành công/), expect.stringMatching(/^Thành công/)]);
    expect(paymentBadge().getByText("Thanh toán thành công")).toBeInTheDocument();
    expect(orderBadge().getByText("Đã xác nhận")).toBeInTheDocument();
  });

  it("an order awaiting Mock payment shows how long the hold lasts and offers cancel but not start", async () => {
    const o = await place("MOCK_PAYMENT");
    await open(o.code);
    expect(orderBadge().getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(screen.getByTestId("collection-note")).toHaveTextContent(/^Giữ hàng chờ thanh toán đến /);
    expect(button("Hủy đơn hàng")).toBeInTheDocument();
    expect(button("Bắt đầu xử lý")).not.toBeInTheDocument();
  });

  it("shows no delivery progress before the order enters processing, and shipping rows only when staff entered them", async () => {
    const o = await place();
    await open(o.code);
    expect(screen.queryByRole("region", { name: "Tiến trình giao hàng" })).not.toBeInTheDocument();
    expect(within(card("Vận chuyển")).getByText("Chưa có thông tin vận chuyển nhân viên nhập.")).toBeInTheDocument();
  });

  it("a shipped order shows the delivery progress and exactly what staff typed", async () => {
    const o = await place();
    await advanceOrder(o.code, "PROCESSING");
    await advanceOrder(o.code, "SHIPPED", { carrier: "GHN", trackingCode: "GHN123", estimatedDelivery: "2026-12-20" });
    await open(o.code);
    expect(screen.getByRole("region", { name: "Tiến trình giao hàng" })).toBeInTheDocument();
    const shipping = card("Vận chuyển");
    expect(within(shipping).getByText("GHN")).toBeInTheDocument();
    expect(within(shipping).getByText("GHN123")).toBeInTheDocument();
    expect(within(shipping).getByText("20/12/2026")).toBeInTheDocument();
    expect(button("Hủy đơn hàng")).not.toBeInTheDocument();
    expect(button("Bắt đầu xử lý")).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Đi tới xử lý giao hàng" })).toHaveAttribute("href", "/admin/xu-ly-giao-hang?tab=dang-giao");
  });

  it("a rejected order shows what was short; no action is offered on a finished order", async () => {
    const [address] = await listAddresses();
    await placeOrder({ lines: [{ productId: "p010", quantity: 3 }], addressId: address.id, paymentMethod: "COD" });
    const second = await placeOrder({ lines: [{ productId: "p010", quantity: 3 }], addressId: address.id, paymentMethod: "COD" });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    await open(second.code);
    expect(orderBadge().getByText("Bị từ chối do hết hàng")).toBeInTheDocument();
    expect(screen.getByText("Sản phẩm không đủ số lượng")).toBeInTheDocument();
    expect(within(screen.getByRole("region", { name: "Thao tác" })).queryAllByRole("button")).toHaveLength(0);
    expect(screen.getByText("Đơn hàng này không còn thao tác nào ở bước này.")).toBeInTheDocument();
  });

  it("the history lists each step with who did it: customer, system and (after starting) the staff member by name", async () => {
    const o = await place();
    await open(o.code);
    const actors = () => within(screen.getByTestId("history")).getAllByTestId("history-actor").map((e) => e.textContent);
    expect(actors()).toEqual(["Khách hàng", "Hệ thống"]);
    fireEvent.click(button("Bắt đầu xử lý")!);
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Bắt đầu xử lý" }));
    await waitFor(() => expect(actors()).toEqual(["Khách hàng", "Hệ thống", ADMIN]), LONG);
  });

  it("an unknown code is a not-found page with a way back, filters carried", async () => {
    search.current = new URLSearchParams("from=trang-thai%3Dda-huy");
    await signInAsAdmin();
    render(<AdminOrderDetailPage code="SS00000000000" />);
    expect(await screen.findByRole("heading", { name: "Không tìm thấy đơn hàng" }, LONG)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Danh sách đơn hàng" })).toHaveAttribute("href", "/admin/don-hang?trang-thai=da-huy");
  });

  it("the back link returns to the same filtered list", async () => {
    const o = await place();
    search.current = new URLSearchParams("from=q%3Dminh%26trang-thai%3Dda-xac-nhan");
    await open(o.code);
    expect(screen.getByRole("link", { name: /Danh sách đơn hàng/ })).toHaveAttribute("href", "/admin/don-hang?q=minh&trang-thai=da-xac-nhan");
  });

  it("never prints a raw code, and no review, return or complaint wording", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "failure");
    await reportPaymentResult(o.code, "success");
    await open(o.code);
    const text = document.body.textContent ?? "";
    expect(text).not.toMatch(RAW_CODES);
    expect(text).not.toMatch(FORBIDDEN_FEATURES);
  });
});

describe("Bắt đầu xử lý", () => {
  it("confirms, moves the order to processing, shows the toast, the delivery progress and the staff name", async () => {
    const o = await place();
    await open(o.code);
    expect(button("Bắt đầu xử lý")).toBeInTheDocument();
    fireEvent.click(button("Bắt đầu xử lý")!);
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("heading", { name: `Bắt đầu xử lý đơn ${o.code}?` })).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Bắt đầu xử lý" }));
    await waitFor(() => expect(orderBadge().getByText("Đang xử lý")).toBeInTheDocument(), LONG);
    expect(screen.getByText(`Đã bắt đầu xử lý đơn ${o.code}`)).toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Tiến trình giao hàng" })).toBeInTheDocument();
    expect(button("Bắt đầu xử lý")).not.toBeInTheDocument();
    expect(button("Hủy đơn hàng")).toBeInTheDocument();
    expect((await getOrder(o.code)).statusHistory.at(-1)).toMatchObject({ status: "PROCESSING", by: ADMIN });
  });

  it("stale: the customer cancelled while the dialog was open -> explained, nothing changes, the page refreshes", async () => {
    const o = await place();
    await open(o.code);
    fireEvent.click(button("Bắt đầu xử lý")!);
    const dialog = await screen.findByRole("dialog");
    await cancelOrder(o.code, "Đổi ý");
    fireEvent.click(within(dialog).getByRole("button", { name: "Bắt đầu xử lý" }));
    expect(await within(dialog).findByRole("alert", undefined, LONG)).toHaveTextContent("vừa chuyển sang “Đã hủy”");
    expect(within(dialog).queryByRole("button", { name: "Bắt đầu xử lý" })).not.toBeInTheDocument();
    fireEvent.click(within(dialog).getByText("Đóng", { selector: "button" }));
    await waitFor(() => expect(orderBadge().getByText("Đã hủy")).toBeInTheDocument(), LONG);
    expect(button("Bắt đầu xử lý")).not.toBeInTheDocument();
    expect((await getOrder(o.code)).statusHistory.some((h) => h.status === "PROCESSING")).toBe(false);
  });
});

describe("cancelling", () => {
  async function openCancel(code: string) {
    await open(code);
    fireEvent.click(button("Hủy đơn hàng")!);
    return screen.findByRole("dialog");
  }

  it("requires a reason, and a note for 'Lý do khác'; the order stays untouched until it is valid", async () => {
    const o = await place();
    const dialog = await openCancel(o.code);
    fireEvent.click(within(dialog).getByRole("button", { name: "Hủy đơn hàng" }));
    expect(within(dialog).getByText("Vui lòng chọn lý do hủy đơn.")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("radio", { name: "Lý do khác" }));
    expect(within(dialog).getByText("Ghi rõ lý do (bắt buộc)")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Hủy đơn hàng" }));
    expect(within(dialog).getByText("Vui lòng ghi rõ lý do.")).toBeInTheDocument();
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");
    expect(within(dialog).getAllByRole("radio").map((r) => (r as HTMLInputElement).labels?.[0]?.textContent)).toEqual(["Hết hàng thực tế", "Khách yêu cầu", "Không liên lạc được", "Lý do khác"]);
  });

  it("cancels an unpaid COD order: toast, 'Đã hủy', reservation released, reason and the staff name in the history", async () => {
    const o = await place();
    const dialog = await openCancel(o.code);
    expect(within(dialog).getByText("Hàng đang giữ cho đơn được nhả về kho.")).toBeInTheDocument();
    expect(within(dialog).queryByText(/hoàn tiền toàn bộ/)).not.toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("radio", { name: "Hết hàng thực tế" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Hủy đơn hàng" }));
    await waitFor(() => expect(orderBadge().getByText("Đã hủy")).toBeInTheDocument(), LONG);
    expect(screen.getByText(`Đã hủy đơn ${o.code}`)).toBeInTheDocument();
    expect(screen.getByTestId("reservation")).toHaveTextContent("Đã nhả hàng về kho");
    expect(screen.getByText("Lý do hủy: Hết hàng thực tế")).toBeInTheDocument();
    expect(within(screen.getByTestId("history")).getAllByTestId("history-actor").at(-1)).toHaveTextContent(ADMIN);
    expect(paymentBadge().getByText("Không phát sinh thanh toán")).toBeInTheDocument();
    expect(button("Hủy đơn hàng")).not.toBeInTheDocument();
  });

  it("cancels a PAID Mock order: the dialog announces the simulated refund; afterwards the refund is recorded and the payment reads 'Đã hoàn tiền'", async () => {
    const o = await place("MOCK_PAYMENT");
    const paid = await reportPaymentResult(o.code, "success");
    const dialog = await openCancel(o.code);
    expect(dialog).toHaveTextContent(/hoàn tiền toàn bộ \(mô phỏng\)/);
    fireEvent.click(within(dialog).getByRole("radio", { name: "Khách yêu cầu" }));
    fireEvent.change(within(dialog).getByLabelText(/Ghi chú/), { target: { value: "Gọi lúc 9h" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Hủy đơn hàng" }));
    await waitFor(() => expect(paymentBadge().getByText("Đã hoàn tiền")).toBeInTheDocument(), LONG);
    expect(orderBadge().getByText("Đã hủy")).toBeInTheDocument();
    expect(within(screen.getByTestId("refunds")).getAllByRole("listitem")).toHaveLength(1);
    expect(screen.getByTestId("refund-total")).toHaveTextContent(new Intl.NumberFormat("vi-VN").format(paid.payment.amount));
    expect(screen.getByText("Lý do hủy: Khách yêu cầu: Gọi lúc 9h")).toBeInTheDocument();
    expect(screen.getByTestId("reservation")).toHaveTextContent("Đã nhả hàng về kho");
    expect(screen.getByText(/Đã ghi nhận hoàn .* \(mô phỏng\)/)).toBeInTheDocument();
  });

  it("stale: the customer cancelled while the dialog was open -> refused with the new status, the customer's cancel is kept", async () => {
    const o = await place();
    const dialog = await openCancel(o.code);
    await cancelOrder(o.code, "Đổi ý");
    fireEvent.click(within(dialog).getByRole("radio", { name: "Khách yêu cầu" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Hủy đơn hàng" }));
    expect(await within(dialog).findByRole("alert", undefined, LONG)).toHaveTextContent("Đơn hàng vừa chuyển sang “Đã hủy”");
    const now = await getOrder(o.code);
    expect(now).toMatchObject({ cancelledBy: "customer", cancelReason: "Đổi ý" });
  });

  it("stale: the order moved to shipping meanwhile -> refused", async () => {
    const o = await place();
    const dialog = await openCancel(o.code);
    await advanceOrder(o.code, "PROCESSING");
    fireEvent.click(within(dialog).getByRole("radio", { name: "Khách yêu cầu" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Hủy đơn hàng" }));
    expect(await within(dialog).findByRole("alert", undefined, LONG)).toHaveTextContent("vừa chuyển sang “Đang xử lý”");
    expect((await getOrder(o.code)).status).toBe("PROCESSING");
  });
});

describe("a staff member who may only view orders", () => {
  it("sees everything but no action buttons, no fulfilment link, and a note about the missing permission", async () => {
    const o = await place();
    await signInAsAdmin();
    restrictStaff("orders.view");
    await open(o.code, "staff");
    expect(orderBadge().getByText("Đã xác nhận")).toBeInTheDocument();
    expect(button("Bắt đầu xử lý")).not.toBeInTheDocument();
    expect(button("Hủy đơn hàng")).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Đi tới xử lý giao hàng" })).not.toBeInTheDocument();
    expect(screen.getByTestId("read-only-note")).toHaveTextContent("Xử lý đơn hàng");
  });

  it("a Staff with the default permissions can act and reaches fulfilment, recorded under their own name", async () => {
    const o = await place();
    await open(o.code, "staff");
    expect(button("Bắt đầu xử lý")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Đi tới xử lý giao hàng" })).toBeInTheDocument();
    fireEvent.click(button("Bắt đầu xử lý")!);
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Bắt đầu xử lý" }));
    await waitFor(async () => expect((await getOrder(o.code)).statusHistory.at(-1)?.by).toBe("Phạm Thu Hà"), LONG);
  });
});

describe("what the customer sees of staff actions", () => {
  it("a staff-cancelled order reads 'Cửa hàng đã hủy đơn hàng' with the reason, and the staff name appears nowhere on the order or tracking page", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    await signInAsAdmin();
    const { cancelOrderAsStaff } = await import("@/lib/api/orderAdmin");
    await cancelOrderAsStaff(o.code, { reason: "OUT_OF_STOCK", expectedStatus: "CONFIRMED" });
    const detail = render(<OrderPage code={o.code} />);
    expect(await screen.findByText(/Cửa hàng đã hủy đơn hàng/, undefined, LONG)).toBeInTheDocument();
    expect(screen.getByText(/Lý do: Hết hàng thực tế/)).toBeInTheDocument();
    for (const name of [ADMIN, "Lê Hoàng", "Hoàng Nam"]) expect(document.body.textContent).not.toContain(name);
    detail.unmount();
    render(<TrackingPage code={o.code} />);
    expect(await screen.findByText(/Cửa hàng đã hủy đơn hàng/, undefined, LONG)).toBeInTheDocument();
    for (const name of [ADMIN, "Hoàng Nam"]) expect(document.body.textContent).not.toContain(name);
  });

  it("an order the staff started processing shows no staff name on the customer's pages either", async () => {
    const o = await place();
    await open(o.code);
    fireEvent.click(button("Bắt đầu xử lý")!);
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Bắt đầu xử lý" }));
    await waitFor(() => expect(orderBadge().getByText("Đang xử lý")).toBeInTheDocument(), LONG);
    cleanup();
    render(<TrackingPage code={o.code} />);
    expect(await screen.findAllByText("Đang chuẩn bị hàng", undefined, LONG)).not.toHaveLength(0);
    expect(document.body.textContent).not.toContain("Hoàng Nam");
  });
});
