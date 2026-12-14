import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { advanceOrder, createAddress, fastForward, getOrder, listAddresses, listOrders, placeOrder, reportPaymentResult, signIn, signOut, signUp, updateAddress } from "@/lib/api";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setCatalog, type CatalogReader } from "@/lib/api/runtime";
import { T0, setup, teardown, type Fixture } from "@/lib/api/testkit";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import type { Product } from "@/lib/models/catalog";
import type { Order, OrderLineInput, PaymentMethod } from "@/lib/models/order";
import { canTrackOrder } from "@/lib/orderRules";
import { OrderPage } from "./OrderPage";
import { OrderView } from "./OrderView";
import { FORBIDDEN_FEATURES, RAW_CODES, generalStatus } from "./orderTestKit";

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

const LONG = { timeout: 4000 };
const LINES: OrderLineInput[] = [{ productId: "p004", quantity: 2 }, { productId: "p022", variantSku: "LAV-00022-02", quantity: 1 }];

let fx: Fixture;
beforeEach(async () => {
  vi.clearAllMocks();
  search.current = "";
  fx = await setup();
});
afterEach(teardown);

async function place(method: PaymentMethod, lines = LINES): Promise<Order> {
  const [address] = await listAddresses();
  const o = await placeOrder({ lines, addressId: address.id, paymentMethod: method });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return o;
}
const heading = (name: string | RegExp, level?: number) => screen.findByRole("heading", { name, ...(level ? { level } : {}) }, LONG);
const region = (name: string) => screen.getByRole("region", { name });
const toast = () => screen.getAllByRole("status").find((el) => /Đã hủy đơn hàng/.test(el.textContent ?? ""))!;

describe("order detail page: the five groups", () => {
  it("shows the code as the h1, the status banner on top, then general, products, delivery, payment and actions", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    expect(await heading(new RegExp(o.code), 1)).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 2, name: "Đặt hàng thành công" })).toBeInTheDocument();
    for (const name of ["Thông tin chung", "Sản phẩm trong đơn", "Thông tin giao hàng", "Thông tin thanh toán", "Thao tác"]) expect(region(name)).toBeInTheDocument();
    expect(screen.getAllByRole("heading", { level: 1 })).toHaveLength(1);
  });

  it("group 1: code, date, order status and payment status as separate labelled badges", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const general = within(region("Thông tin chung"));
    expect(general.getByText(o.code)).toBeInTheDocument();
    expect(general.getByText("12/12/2026 10:00")).toBeInTheDocument();
    expect(within(generalStatus("Trạng thái đơn hàng")).getByText("Đã xác nhận")).toBeInTheDocument();
    expect(within(generalStatus("Trạng thái thanh toán")).getByText("Chờ thanh toán")).toBeInTheDocument();
  });

  it("group 2: image, name, SKU, variant, quantity, unit price at ordering and line total for every line", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const lines = within(region("Sản phẩm trong đơn")).getAllByTestId("order-line");
    expect(lines).toHaveLength(2);
    expect(within(lines[0]).getByText("449.000₫")).toBeInTheDocument();
    expect(within(lines[0]).getByText("590.000₫")).toBeInTheDocument(); // list price struck through
    expect(within(lines[0]).getByText("× 2")).toBeInTheDocument();
    expect(within(lines[0]).getByTestId("order-line-total")).toHaveTextContent("898.000₫");
    expect(within(lines[1]).getByText(/Kích cỡ: M/)).toBeInTheDocument();
    expect(within(lines[1]).getByText(/Mã SKU: LAV-00022-02/)).toBeInTheDocument();
  });

  it("group 3: recipient, phone, address and the 'will be updated' note before shipping", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const delivery = within(region("Thông tin giao hàng"));
    expect(delivery.getByTestId("delivery-recipient")).toHaveTextContent(o.shippingAddress.recipient);
    expect(delivery.getByTestId("delivery-phone")).toHaveTextContent(o.shippingAddress.phone);
    expect(delivery.getByTestId("delivery-address")).toHaveTextContent(o.shippingAddress.fullAddress);
    expect(delivery.getByText("Giao hàng tiêu chuẩn")).toBeInTheDocument();
    expect(delivery.getByTestId("delivery-note")).toHaveTextContent("Thông tin vận chuyển sẽ được cập nhật khi đơn hàng được giao cho đơn vị vận chuyển");
    expect(delivery.queryByText("Mã vận đơn")).toBeNull();
  });

  it("group 3 after staff ship the order: only the fields staff entered", async () => {
    const o = await place("COD");
    await advanceOrder(o.code, "PROCESSING");
    await advanceOrder(o.code, "SHIPPED", { carrier: "Giao Hàng Nhanh", trackingCode: "GHN1", estimatedDelivery: "2026-12-20" });
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đang được giao");
    const delivery = within(region("Thông tin giao hàng"));
    expect(delivery.getByText("Giao Hàng Nhanh")).toBeInTheDocument();
    expect(delivery.getByText("GHN1")).toBeInTheDocument();
    expect(delivery.getByText("20/12/2026")).toBeInTheDocument();
    expect(delivery.queryByTestId("delivery-note")).toBeNull();
    // the shipping info is in the delivery group once, not repeated under the banner
    expect(screen.getAllByText("GHN1")).toHaveLength(1);
  });

  it("group 4: method, status, 'Tổng tiền hàng', 'Miễn phí' shipping, bold order total and the COD amount due", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const pay = within(region("Thông tin thanh toán"));
    expect(pay.getByTestId("payment-method")).toHaveTextContent("Thanh toán khi nhận hàng (COD)");
    expect(pay.getByText("Tổng tiền hàng")).toBeInTheDocument();
    expect(pay.getByTestId("receipt-subtotal")).toHaveTextContent("1.237.000₫");
    expect(pay.getByTestId("receipt-shipping")).toHaveTextContent("Miễn phí");
    expect(pay.getByText("Tổng giá trị đơn hàng")).toBeInTheDocument();
    expect(pay.getByTestId("order-total")).toHaveTextContent("1.237.000₫");
    expect(pay.getByText("Thanh toán khi nhận hàng — số tiền cần thanh toán: 1.237.000₫.")).toBeInTheDocument();
    expect(pay.queryByTestId("refund-info")).toBeNull();
    expect(pay.queryByText("Giảm giá")).toBeNull();
  });

  it("a shipping fee is shown as money when there is one", async () => {
    const o = await place("COD", [{ productId: "p010", quantity: 1 }]);
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(screen.getByTestId("receipt-shipping")).toHaveTextContent(o.shippingFee === 0 ? "Miễn phí" : "30.000₫");
  });
});

describe("order detail page: actions are hidden, never disabled", () => {
  it("COD confirmed: track, cancel and back to the list; no pay button, no COD switch, no shopping link", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const actions = within(region("Thao tác"));
    expect(actions.getByRole("link", { name: "Theo dõi đơn hàng" })).toHaveAttribute("href", `/don-hang/${o.code}/theo-doi`);
    expect(actions.getByRole("button", { name: "Hủy đơn hàng" })).toBeEnabled();
    expect(actions.getByRole("link", { name: /Quay lại danh sách đơn hàng/ })).toHaveAttribute("href", "/don-hang");
    expect(screen.queryByRole("link", { name: /Thanh toán/ })).toBeNull();
    expect(screen.queryByText(/Chuyển sang thanh toán khi nhận hàng/)).toBeNull();
    expect(screen.queryByRole("link", { name: "Tiếp tục mua sắm" })).toBeNull();
    expect(actions.queryAllByRole("button", { hidden: true }).every((b) => !(b as HTMLButtonElement).disabled)).toBe(true);
  });

  it("pending Mock Payment: 'Thanh toán ngay' before an attempt, 'Thanh toán lại' after a failed one, gone when the hold ends", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đang chờ thanh toán");
    expect(within(region("Thao tác")).getByRole("link", { name: "Thanh toán ngay" })).toHaveAttribute("href", `/thanh-toan/cong-thanh-toan/${o.code}`);
    await reportPaymentResult(o.code, "failure");
    expect(await within(region("Thao tác")).findByRole("link", { name: "Thanh toán lại" })).toBeInTheDocument();
    expect(within(region("Thao tác")).getByRole("button", { name: "Hủy đơn hàng" })).toBeInTheDocument();
    await fastForward(15 * 60_000);
    await heading("Đơn hàng đã hết hạn");
    await waitFor(() => expect(screen.queryByRole("link", { name: /Thanh toán (lại|ngay)/ })).toBeNull());
    expect(screen.queryByRole("button", { name: "Hủy đơn hàng" })).toBeNull();
    expect(within(region("Thao tác")).getByRole("link", { name: "Theo dõi đơn hàng" })).toBeInTheDocument();
  });

  it("a rejected order offers the cart and the way back, but not track, pay or cancel", async () => {
    const o = await place("COD", [{ productId: "p010", quantity: 3 }]);
    // stock is taken away between quote and check, so the stock check refuses the order
    const db = JSON.parse(fx.storage.getItem("shopsphere.mock-db")!);
    db.shipped.p010 = 10_000;
    fx.storage.setItem("shopsphere.mock-db", JSON.stringify(db));
    render(<OrderPage code={o.code} />);
    await heading("Không thể đặt hàng do không đủ tồn kho");
    const actions = within(region("Thao tác"));
    expect(actions.getByRole("link", { name: "Quay lại giỏ hàng" })).toBeInTheDocument();
    expect(actions.queryByRole("link", { name: "Theo dõi đơn hàng" })).toBeNull();
    expect(actions.queryByRole("button", { name: "Hủy đơn hàng" })).toBeNull();
    expect(within(generalStatus("Trạng thái thanh toán")).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
  });

  it("'Quay lại danh sách đơn hàng' returns to the list with the filters the customer came from; junk in `from` is ignored", async () => {
    const o = await place("COD");
    search.current = `from=${encodeURIComponent("tab=da-xac-nhan&tt_tt=cho-thanh-toan&trang=2")}`;
    const { unmount } = render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(within(region("Thao tác")).getByRole("link", { name: /Quay lại danh sách đơn hàng/ })).toHaveAttribute("href", "/don-hang?tab=da-xac-nhan&tt_tt=cho-thanh-toan&trang=2");
    unmount();
    search.current = `from=${encodeURIComponent("https://evil.example/phish")}`;
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(within(region("Thao tác")).getByRole("link", { name: /Quay lại danh sách đơn hàng/ })).toHaveAttribute("href", "/don-hang");
  });
});

describe("order detail page: cancel with a reason", () => {
  const openDialog = async () => {
    fireEvent.click(within(region("Thao tác")).getByRole("button", { name: "Hủy đơn hàng" }));
    return screen.findByRole("dialog", { name: "Hủy đơn hàng này?" });
  };

  it("explains what happens and lists the four optional reasons", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const dialog = within(await openDialog());
    expect(dialog.getByText(/hàng đang giữ cho bạn được nhả về kho/)).toBeInTheDocument();
    expect(dialog.getAllByRole("radio").map((r) => (r as HTMLInputElement).value)).toEqual(["Đổi ý", "Đặt nhầm sản phẩm", "Tìm được giá tốt hơn", "Lý do khác"]);
    expect(dialog.getAllByRole("radio").every((r) => !(r as HTMLInputElement).checked)).toBe(true);
    expect(dialog.getByText(/không bắt buộc/)).toBeInTheDocument();
  });

  it("cancels with a chosen reason: toast, cancelled state, the reason on the page; no refund for an unpaid order", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const dialog = within(await openDialog());
    fireEvent.click(dialog.getByRole("radio", { name: "Tìm được giá tốt hơn" }));
    fireEvent.click(dialog.getByRole("button", { name: "Hủy đơn hàng" }));
    await heading("Đơn hàng đã hủy");
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(toast().textContent).toMatch(/Đã hủy đơn hàng.*Hàng đang giữ cho bạn đã được nhả về kho/);
    expect(screen.getByText("Lý do: Tìm được giá tốt hơn")).toBeInTheDocument();
    expect((await getOrder(o.code)).cancelReason).toBe("Tìm được giá tốt hơn");
    expect((await getOrder(o.code)).cancelledBy).toBe("customer");
    expect(within(region("Thông tin thanh toán")).queryByTestId("refund-info")).toBeNull();
    expect(within(generalStatus("Trạng thái thanh toán")).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
    expect(within(region("Thao tác")).queryByRole("button", { name: "Hủy đơn hàng" })).toBeNull();
  });

  it("cancels with no reason at all, and with 'Lý do khác' plus free text", async () => {
    const a = await place("COD");
    const { unmount } = render(<OrderPage code={a.code} />);
    await heading("Đặt hàng thành công");
    fireEvent.click(within(await openDialog()).getByRole("button", { name: "Hủy đơn hàng" }));
    await heading("Đơn hàng đã hủy");
    expect((await getOrder(a.code)).cancelReason).toBeUndefined();
    expect(screen.queryByText(/^Lý do:/)).toBeNull();
    unmount();

    const b = await place("COD");
    render(<OrderPage code={b.code} />);
    await heading("Đặt hàng thành công");
    const dialog = within(await openDialog());
    fireEvent.click(dialog.getByRole("radio", { name: "Lý do khác" }));
    fireEvent.change(dialog.getByLabelText(/cho chúng tôi biết thêm/), { target: { value: "  Địa chỉ nhận đã đổi  " } });
    fireEvent.click(dialog.getByRole("button", { name: "Hủy đơn hàng" }));
    await heading("Đơn hàng đã hủy");
    expect((await getOrder(b.code)).cancelReason).toBe("Lý do khác: Địa chỉ nhận đã đổi");
  });

  it("a paid order: the dialog says the money is refunded, the toast and the payment group show the refund", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const dialog = within(await openDialog());
    expect(dialog.getByText(/Số tiền đã thanh toán \(1\.237\.000₫\) sẽ được hoàn lại \(mô phỏng\)/)).toBeInTheDocument();
    fireEvent.click(dialog.getByRole("radio", { name: "Đổi ý" }));
    fireEvent.click(dialog.getByRole("button", { name: "Hủy đơn hàng" }));
    await heading("Đơn hàng đã hủy");
    expect(toast().textContent).toMatch(/1\.237\.000₫ sẽ được hoàn lại \(mô phỏng\)/);
    const refund = within(await screen.findByTestId("refund-info"));
    expect(refund.getAllByTestId("refund-entry")).toHaveLength(1);
    expect(refund.getByTestId("refund-total")).toHaveTextContent("1.237.000₫");
    expect(refund.getByTestId("refund-remaining")).toHaveTextContent("0₫");
    expect(within(generalStatus("Trạng thái thanh toán")).getByText("Đã hoàn tiền")).toBeInTheDocument();
  });

  it("explains the refusal when staff moved the order on, closes with 'Đóng', and refreshes to the new state", async () => {
    const o = await place("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const dialogEl = await openDialog();
    const dialog = within(dialogEl);
    await advanceOrder(o.code, "PROCESSING");
    fireEvent.click(dialog.getByRole("button", { name: "Hủy đơn hàng" }));
    expect(await dialog.findByRole("alert")).toHaveTextContent("Đơn hàng đã chuyển sang bước xử lý nên không thể hủy.");
    await heading("Đơn hàng đang được xử lý");
    expect(dialog.queryByRole("button", { name: "Hủy đơn hàng" })).toBeNull();
    fireEvent.click(dialog.getByText("Đóng", { selector: "button" }));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.queryByRole("button", { name: "Hủy đơn hàng" })).toBeNull();
    expect((await getOrder(o.code)).status).toBe("PROCESSING");
  });

  it("when the hold lapsed meanwhile, says the order expired instead", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đang chờ thanh toán");
    const dialog = within(await openDialog());
    await fastForward(15 * 60_000);
    fireEvent.click(dialog.getByRole("button", { name: "Hủy đơn hàng" }));
    expect(await dialog.findByRole("alert")).toHaveTextContent(/đã hết hạn và không thể hủy/);
  });
});

describe("order detail page: refund information", () => {
  it("a partially refunded order lists each refund, the total returned and what is still paid", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    await advanceOrder(o.code, "PROCESSING");
    const { refundOrder } = await import("@/lib/api");
    await refundOrder(o.code, 100_000, "Hoàn tiền một phần");
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đang được xử lý");
    const refund = within(await screen.findByTestId("refund-info"));
    expect(refund.getByText("Hoàn tiền một phần")).toBeInTheDocument();
    expect(refund.getByTestId("refund-total")).toHaveTextContent("100.000₫");
    expect(refund.getByTestId("refund-remaining")).toHaveTextContent("1.137.000₫");
    expect(within(generalStatus("Trạng thái thanh toán")).getByText("Đã hoàn tiền một phần")).toBeInTheDocument();
  });

  it("an order that was never refunded has no refund block", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(screen.queryByTestId("refund-info")).toBeNull();
  });
});

describe("order detail page: the stored snapshot", () => {
  it("does not change when the catalog price and name, or the address book, change after ordering", async () => {
    const o = await place("COD");
    const repriced: CatalogReader = {
      getProduct: (id) => {
        const p = PRODUCTS.find((x) => x.id === id) as Product;
        return { ...p, name: `${p.name} (đã đổi tên)`, price: 1, salePrice: undefined };
      },
    };
    setCatalog(repriced);
    const [address] = await listAddresses();
    await updateAddress(address.id, { ...address, recipient: "Người khác", street: "99 Đường mới" });
    await createAddress({ ...address, label: "Văn phòng", recipient: "Người thứ ba", street: "1 Phố khác", isDefault: true });
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const lines = within(region("Sản phẩm trong đơn")).getAllByTestId("order-line");
    expect(within(lines[0]).getByText("449.000₫")).toBeInTheDocument();
    expect(within(lines[0]).getByTestId("order-line-total")).toHaveTextContent("898.000₫");
    expect(region("Sản phẩm trong đơn").textContent).not.toMatch(/đã đổi tên/);
    expect(screen.getByTestId("order-total")).toHaveTextContent("1.237.000₫");
    const delivery = within(region("Thông tin giao hàng"));
    expect(delivery.getByTestId("delivery-recipient")).toHaveTextContent(o.shippingAddress.recipient);
    expect(delivery.getByTestId("delivery-address")).toHaveTextContent(o.shippingAddress.fullAddress);
    expect(region("Thông tin giao hàng").textContent).not.toMatch(/Người khác|99 Đường mới|Người thứ ba/);
  });

  it("links a product name to its page only while the product still exists", async () => {
    const o = await place("COD");
    const stored = await getOrder(o.code);
    const withRemoved: Order = { ...stored, lines: [...stored.lines, { ...stored.lines[0], productId: "p-removed", variantSku: undefined, name: "Sản phẩm đã gỡ", sku: "GONE-1" }] };
    render(<OrderView order={withRemoved} />);
    const existing = await screen.findByRole("link", { name: stored.lines[0].name });
    expect(existing.getAttribute("href")).toMatch(/^\/san-pham\//);
    expect(screen.getByText("Sản phẩm đã gỡ")).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Sản phẩm đã gỡ" })).toBeNull();
  });
});

describe("order detail page: access control", () => {
  it("another customer's order reads exactly like a code that does not exist", async () => {
    const o = await place("COD");
    await signOut();
    await signUp({ name: "Trần Văn B", email: "b@example.vn", phone: "0912345678", password: "matkhau456" });
    const mine = render(<OrderPage code={o.code} />);
    expect(await screen.findByRole("heading", { name: "Không tìm thấy đơn hàng" })).toBeInTheDocument();
    const text = mine.container.textContent;
    expect(screen.queryByText(o.code)).toBeNull();
    mine.unmount();
    render(<OrderPage code="SS000000000000" />);
    expect(await screen.findByRole("heading", { name: "Không tìm thấy đơn hàng" })).toBeInTheDocument();
    expect(document.body.textContent).toBe(text);
  });

  it("a signed-out visitor goes to sign-in and comes back to the order", async () => {
    const o = await place("COD");
    await signOut();
    render(<OrderPage code={o.code} />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/dang-nhap?next=${encodeURIComponent(`/don-hang/${o.code}`)}`));
    expect(screen.queryByText(o.code)).toBeNull();
    await signIn({ identifier: "minhanh@example.vn", password: "matkhau123" });
  });
});

describe("order detail page: the demo orders in every status", () => {
  it("renders each seeded order with the right actions, no raw codes and none of the left-out features", async () => {
    teardown();
    await setup({ seeded: true });
    const { items } = await listOrders({ limit: 50 });
    expect(items).toHaveLength(15);
    const seen = new Set<string>();
    for (const order of items) {
      const { container, unmount } = render(<OrderPage code={order.code} />);
      await screen.findByRole("heading", { level: 1, name: new RegExp(order.code) }, LONG);
      seen.add(order.status);
      const main = container.textContent ?? "";
      expect(main, order.code).not.toMatch(RAW_CODES);
      expect(main, order.code).not.toMatch(FORBIDDEN_FEATURES);
      const actions = within(region("Thao tác"));
      expect(actions.queryByRole("link", { name: "Theo dõi đơn hàng" }) !== null, `${order.status} track`).toBe(canTrackOrder(order));
      expect(actions.queryByRole("link", { name: /Quay lại danh sách đơn hàng/ }), order.status).not.toBeNull();
      expect(actions.queryByRole("button", { name: "Hủy đơn hàng" }) !== null, `${order.status} cancel`).toBe(order.status === "CONFIRMED" || (order.status === "PENDING_PAYMENT" && Date.parse(order.expiresAt!) > T0));
      for (const g of ["Thông tin chung", "Sản phẩm trong đơn", "Thông tin giao hàng", "Thông tin thanh toán"]) expect(region(g)).toBeInTheDocument();
      unmount();
    }
    expect([...seen].sort()).toEqual(["CANCELLED", "COMPLETED", "CONFIRMED", "EXPIRED", "PENDING_INVENTORY", "PENDING_PAYMENT", "PROCESSING", "REJECTED_OUT_OF_STOCK", "SHIPPED"]);
  });
});
