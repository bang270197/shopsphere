import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CART_STORAGE_KEY, addToCart, readCart } from "@/features/cart/cartStore";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { getOrder, listAddresses, placeOrder, quoteOrder } from "@/lib/api";
import { setCatalog } from "@/lib/api/runtime";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import type { Product } from "@/lib/models/catalog";
import { CheckoutPage } from "./CheckoutPage";

const router = { push: vi.fn(), replace: vi.fn() };
vi.mock("next/navigation", () => ({ useRouter: () => router }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

let fx: Fixture;
const product = (id: string) => PRODUCTS.find((p) => p.id === id) as Product;

beforeEach(async () => {
  window.localStorage.clear();
  router.push.mockClear();
  router.replace.mockClear();
  fx = await setup();
});
afterEach(teardown);

async function renderCheckout() {
  render(<CheckoutPage />);
  await screen.findByRole("heading", { name: "Địa chỉ giao hàng" });
  await waitFor(() => expect(screen.getAllByTestId("summary-total").length).toBeGreaterThan(0));
}
const confirmButtons = () => screen.getAllByRole("button", { name: /đặt hàng/i });

describe("redirect guards", () => {
  it("sends a signed-out visitor to sign in with next=/thanh-toan", async () => {
    await setup({ signedIn: false });
    addToCart({ productId: "p004" }, 1);
    render(<CheckoutPage />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/dang-nhap?next=%2Fthanh-toan"));
  });

  it("sends an empty cart back to /gio-hang", async () => {
    render(<CheckoutPage />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/gio-hang"));
  });

  it("sends a cart holding an unavailable line back to /gio-hang", async () => {
    addToCart({ productId: "p004" }, 1);
    addToCart({ productId: "p007" }, 1); // out of stock
    render(<CheckoutPage />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/gio-hang"));
  });
});

describe("the four sections", () => {
  beforeEach(() => addToCart({ productId: "p004" }, 2));

  it("shows address, read-only items, payment method and confirmation, with the summary from the quote", async () => {
    await renderCheckout();
    for (const name of ["Địa chỉ giao hàng", "Sản phẩm trong đơn", "Phương thức thanh toán", "Xác nhận đơn hàng"]) {
      expect(screen.getByRole("heading", { name })).toBeInTheDocument();
    }
    // 1: the default address is preselected and badged
    const cards = screen.getAllByTestId("address-card");
    expect(cards).toHaveLength(2);
    expect(within(cards[0]).getByRole("radio")).toBeChecked();
    expect(within(cards[0]).getByText("Mặc định")).toBeInTheDocument();
    // 2: items are a read-only review from the system quote
    const items = screen.getByRole("region", { name: "Sản phẩm trong đơn" });
    expect(within(items).getByText(product("p004").name)).toBeInTheDocument();
    expect(within(items).getByTestId("order-line-total")).toHaveTextContent("898.000₫");
    expect(within(items).queryByRole("textbox")).toBeNull();
    expect(within(items).queryByRole("spinbutton")).toBeNull();
    expect(within(items).queryByRole("button")).toBeNull();
    // 3: both methods, COD preselected
    expect(screen.getByRole("radio", { name: /Thanh toán khi nhận hàng \(COD\)/ })).toBeChecked();
    expect(screen.getByRole("radio", { name: /Mock Payment/ })).not.toBeChecked();
    // sticky summary equals the adapter's quote
    const quote = await quoteOrder({ lines: [{ productId: "p004", quantity: 2 }] });
    expect(screen.getAllByTestId("summary-total")[0]).toHaveTextContent("898.000₫");
    expect(quote.total).toBe(898000);
    expect(screen.getAllByTestId("receipt-shipping")[0]).toHaveTextContent("Miễn phí");
    expect(screen.getByTestId("confirm-total")).toHaveTextContent("898.000₫");
    expect(screen.getByTestId("bar-total")).toHaveTextContent("898.000₫");
  });

  it("charges shipping under 500.000₫ and says how much more earns free shipping", async () => {
    window.localStorage.clear();
    addToCart({ productId: "p010" }, 1); // 359.000₫
    await renderCheckout();
    expect(screen.getAllByTestId("receipt-shipping")[0]).toHaveTextContent("30.000₫");
    expect(screen.getAllByTestId("summary-total")[0]).toHaveTextContent("389.000₫");
    expect(screen.getByText(/Mua thêm 141\.000₫ để được miễn phí vận chuyển/)).toBeInTheDocument();
  });

  it("disables ordering until an address is chosen, and says why", async () => {
    await renderCheckout();
    for (const a of await listAddresses()) {
      const { deleteAddress } = await import("@/lib/api");
      await act(() => deleteAddress(a.id));
    }
    expect(await screen.findByText("Bạn chưa có địa chỉ giao hàng nào")).toBeInTheDocument();
    for (const b of confirmButtons()) expect(b).toBeDisabled();
    expect(screen.getByText("Chọn địa chỉ giao hàng để đặt hàng.")).toBeInTheDocument();
  });
});

describe("placing the order", () => {
  beforeEach(() => addToCart({ productId: "p004" }, 2));

  it("COD: stores the order from identifiers only, keeps the cart until the stock check accepts it and opens the confirmation page", async () => {
    await renderCheckout();
    fireEvent.click(confirmButtons()[0]);
    await waitFor(() => expect(router.push).toHaveBeenCalledTimes(1));
    const code = router.push.mock.calls[0][0].replace("/don-hang/", "");
    expect(code).toMatch(/^SS20261212\d{4}$/);
    const order = await getOrder(code);
    expect(order).toMatchObject({ status: "PENDING_INVENTORY", total: 898000, payment: { method: "COD", status: "PENDING" } });
    expect(order.lines[0]).toMatchObject({ productId: "p004", quantity: 2, unitPrice: 449000 });
    expect(readCart()).toEqual([{ productId: "p004", quantity: 2 }]);
    expect(router.replace).not.toHaveBeenCalledWith("/gio-hang");
  });

  it("Mock Payment: the chosen method reaches the order", async () => {
    await renderCheckout();
    fireEvent.click(screen.getByRole("radio", { name: /Mock Payment/ }));
    fireEvent.click(confirmButtons()[0]);
    await waitFor(() => expect(router.push).toHaveBeenCalled());
    const order = await getOrder(router.push.mock.calls[0][0].replace("/don-hang/", ""));
    expect(order.payment.method).toBe("MOCK_PAYMENT");
  });

  it("orders to the address the customer picked", async () => {
    await renderCheckout();
    const second = screen.getAllByTestId("address-card")[1];
    fireEvent.click(within(second).getByRole("radio"));
    expect(within(second).getByRole("radio")).toBeChecked();
    fireEvent.click(confirmButtons()[0]);
    await waitFor(() => expect(router.push).toHaveBeenCalled());
    const order = await getOrder(router.push.mock.calls[0][0].replace("/don-hang/", ""));
    expect(order.shippingAddress.province).toBe("TP. Hồ Chí Minh");
  });

  it("ignores a tampered cart: a stored price or total changes neither the quote shown nor the order", async () => {
    window.localStorage.setItem(
      CART_STORAGE_KEY,
      JSON.stringify([{ productId: "p004", quantity: 2, price: 1, unitPrice: 1, lineTotal: 1, total: 1, salePrice: 1 }]),
    );
    await renderCheckout();
    expect(screen.getAllByTestId("summary-total")[0]).toHaveTextContent("898.000₫");
    fireEvent.click(confirmButtons()[0]);
    await waitFor(() => expect(router.push).toHaveBeenCalled());
    const order = await getOrder(router.push.mock.calls[0][0].replace("/don-hang/", ""));
    expect(order.total).toBe(898000);
    expect(order.lines[0].unitPrice).toBe(449000);
  });

  it("PRICE_CHANGED: shows the new total, asks for a fresh confirmation, then places at the new price", async () => {
    await renderCheckout();
    setCatalog({ getProduct: (id) => (id === "p004" ? { ...product("p004"), salePrice: 400000 } : undefined) });
    fireEvent.click(confirmButtons()[0]);
    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("Giá đã thay đổi");
    expect(alert).toHaveTextContent("898.000₫");
    expect(alert).toHaveTextContent("800.000₫");
    expect(router.push).not.toHaveBeenCalled();
    expect(screen.getAllByTestId("summary-total")[0]).toHaveTextContent("800.000₫");
    const reconfirm = screen.getAllByRole("button", { name: "Xác nhận giá mới và đặt hàng" });
    expect(reconfirm.length).toBeGreaterThan(0);
    fireEvent.click(reconfirm[0]);
    await waitFor(() => expect(router.push).toHaveBeenCalled());
    expect((await getOrder(router.push.mock.calls[0][0].replace("/don-hang/", ""))).total).toBe(800000);
  });

  it("OUT_OF_STOCK: names each line with requested vs available and links back to the cart", async () => {
    await renderCheckout();
    setCatalog({ getProduct: (id) => (id === "p004" ? { ...product("p004"), stock: 1 } : undefined) });
    fireEvent.click(confirmButtons()[0]);
    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("Một số sản phẩm không đủ số lượng");
    expect(alert).toHaveTextContent(`${product("p004").name}: bạn chọn 2, hiện chỉ còn 1.`);
    expect(within(alert).getByRole("link", { name: /Quay lại giỏ hàng/ })).toHaveAttribute("href", "/gio-hang");
    expect(router.push).not.toHaveBeenCalled();
    expect(readCart()).toHaveLength(1);
  });

  it("does not place a second order on a double click", async () => {
    await renderCheckout();
    const [button] = confirmButtons();
    fireEvent.click(button);
    fireEvent.click(button);
    await waitFor(() => expect(router.push).toHaveBeenCalled());
    const { readDb } = await import("@/lib/api/mockDb");
    expect(readDb().orders).toHaveLength(1);
  });
});

describe("address management", () => {
  beforeEach(() => addToCart({ productId: "p004" }, 1));

  it("opens a dialog and shows a message for every invalid field without saving", async () => {
    await renderCheckout();
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm địa chỉ mới" }));
    const dialog = await screen.findByRole("dialog", { name: "Thêm địa chỉ giao hàng" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu địa chỉ" }));
    expect(within(dialog).getByRole("alert")).toHaveTextContent("Có 4 thông tin chưa hợp lệ");
    expect(within(dialog).getByText(/Nhập họ tên người nhận/)).toBeInTheDocument();
    expect(within(dialog).getByText("Nhập số điện thoại người nhận.")).toBeInTheDocument();
    expect(within(dialog).getByText("Chọn tỉnh/thành phố.")).toBeInTheDocument();
    expect(within(dialog).getByText(/Nhập địa chỉ cụ thể/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText("Họ và tên")).toHaveAttribute("aria-invalid", "true");
    expect(within(dialog).getByLabelText("Họ và tên")).toHaveFocus();
    expect(await listAddresses()).toHaveLength(2);
  });

  it("checks the phone format (10 digits starting with 0)", async () => {
    await renderCheckout();
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm địa chỉ mới" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText("Số điện thoại"), { target: { value: "912345678" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu địa chỉ" }));
    expect(within(dialog).getByText("Số điện thoại gồm 10 chữ số và bắt đầu bằng 0.")).toBeInTheDocument();
  });

  it("adds an address through cascading selects and selects it", async () => {
    await renderCheckout();
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm địa chỉ mới" }));
    const dialog = await screen.findByRole("dialog");
    const d = within(dialog);
    fireEvent.change(d.getByLabelText("Họ và tên"), { target: { value: "Lê Thị Hoa" } });
    fireEvent.change(d.getByLabelText("Số điện thoại"), { target: { value: "0933444555" } });
    expect(d.getByLabelText("Quận/Huyện")).toBeDisabled();
    fireEvent.change(d.getByLabelText("Tỉnh/Thành phố"), { target: { value: "da-nang" } });
    expect(d.getByRole("option", { name: "Quận Hải Châu" })).toBeInTheDocument();
    expect(d.queryByRole("option", { name: "Quận 1" })).toBeNull();
    fireEvent.change(d.getByLabelText("Quận/Huyện"), { target: { value: "hai-chau" } });
    fireEvent.change(d.getByLabelText("Phường/Xã"), { target: { value: "thach-thang" } });
    fireEvent.change(d.getByLabelText("Địa chỉ cụ thể"), { target: { value: "25 Bạch Đằng" } });
    fireEvent.click(d.getByRole("radio", { name: "Văn phòng" }));
    fireEvent.click(d.getByRole("button", { name: "Lưu địa chỉ" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    const cards = screen.getAllByTestId("address-card");
    expect(cards).toHaveLength(3);
    const added = cards.find((c) => within(c).queryByText("Lê Thị Hoa"))!;
    expect(within(added).getByRole("radio")).toBeChecked();
    expect(within(added).getByText("Văn phòng")).toBeInTheDocument();
    expect(added).toHaveTextContent("25 Bạch Đằng, Phường Thạch Thang, Quận Hải Châu, Đà Nẵng");
  });

  it("edits an address", async () => {
    await renderCheckout();
    fireEvent.click(screen.getAllByRole("button", { name: /^Sửa địa chỉ/ })[1]);
    const dialog = await screen.findByRole("dialog", { name: "Sửa địa chỉ giao hàng" });
    fireEvent.change(within(dialog).getByLabelText("Họ và tên"), { target: { value: "Phạm Quốc Bảo" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu thay đổi" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(screen.getAllByTestId("address-card")).toHaveLength(2);
    expect(screen.getByText("Phạm Quốc Bảo")).toBeInTheDocument();
  });

  it("sets another address as the default", async () => {
    await renderCheckout();
    fireEvent.click(screen.getByRole("button", { name: /^Đặt địa chỉ của .* làm mặc định/ }));
    await waitFor(() => expect(within(screen.getAllByTestId("address-card")[0]).getByText("Mặc định")).toBeInTheDocument());
    expect((await listAddresses()).filter((a) => a.isDefault)).toHaveLength(1);
    expect((await listAddresses())[0].id).not.toBe("addr-seed-1");
  });

  it("deleting the selected address forces a new choice before ordering", async () => {
    await renderCheckout();
    fireEvent.click(screen.getAllByRole("button", { name: /^Xóa địa chỉ/ })[0]);
    const dialog = await screen.findByRole("dialog", { name: "Xóa địa chỉ giao hàng" });
    expect(dialog).toHaveTextContent("Sau khi xóa, bạn cần chọn lại địa chỉ giao hàng");
    fireEvent.click(within(dialog).getByRole("button", { name: "Xóa địa chỉ" }));
    await waitFor(() => expect(screen.getAllByTestId("address-card")).toHaveLength(1));
    expect(screen.getByRole("radio", { name: /Nguyễn Minh Anh/ })).not.toBeChecked();
    expect(screen.getByText("Hãy chọn một địa chỉ giao hàng để tiếp tục.")).toBeInTheDocument();
    for (const b of confirmButtons()) expect(b).toBeDisabled();
    fireEvent.click(screen.getByRole("radio", { name: /Nguyễn Minh Anh/ }));
    await waitFor(() => expect(confirmButtons()[0]).toBeEnabled());
  });

  it("closes the dialog with Escape and returns focus to the button that opened it", async () => {
    await renderCheckout();
    const opener = screen.getByRole("button", { name: "+ Thêm địa chỉ mới" });
    opener.focus();
    fireEvent.click(opener);
    await screen.findByRole("dialog");
    fireEvent.keyDown(document, { key: "Escape" });
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(opener).toHaveFocus();
  });
});

describe("a placed order is independent of the cart and the catalog afterwards", () => {
  it("keeps its snapshot when the cart is emptied", async () => {
    addToCart({ productId: "p004" }, 2);
    const [address] = await listAddresses();
    const order = await placeOrder({ lines: [{ productId: "p004", quantity: 2 }], addressId: address.id, paymentMethod: "COD" });
    window.localStorage.clear();
    act(() => fx.advance(INVENTORY_CHECK_LATENCY_MS));
    expect((await getOrder(order.code)).total).toBe(898000);
  });
});
