import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { CART_STORAGE_KEY, addToCart, readCart } from "./cartStore";
import { CartBadge } from "./CartBadge";
import { CartPage } from "./CartPage";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

function seed(...lines: Parameters<typeof addToCart>[]) {
  for (const [ref, q] of lines) addToCart(ref, q);
}

async function renderCart() {
  render(<CartPage suggestions={<p>Gợi ý sản phẩm</p>} />);
  await waitFor(() => expect(screen.queryByRole("status", { name: "Đang tải giỏ hàng" })).not.toBeInTheDocument());
}

const rows = () => screen.queryAllByTestId("cart-line");
const subtotal = () => screen.getByTestId("subtotal").textContent;
const checkout = () => screen.getAllByRole("link", { name: "Tiến hành thanh toán" })[0];

beforeEach(() => {
  window.localStorage.clear();
  window.sessionStorage.clear();
});

describe("CartPage", () => {
  it("server-renders only a skeleton (the cart lives in the browser), so hydration cannot mismatch", () => {
    window.localStorage.setItem(CART_STORAGE_KEY, JSON.stringify([{ productId: "p004", quantity: 2 }]));
    const html = renderToString(<CartPage suggestions={<p>Gợi ý sản phẩm</p>} />);
    expect(html).toContain('aria-label="Đang tải giỏ hàng"');
    expect(html).not.toContain("cart-line");
    expect(html).not.toContain("trống");
    expect(renderToString(<CartBadge />)).toContain("0 sản phẩm trong giỏ");
  });

  it("shows the empty state with suggestions and a way back to shopping", async () => {
    render(<CartPage suggestions={<p>Gợi ý sản phẩm</p>} />);
    expect(await screen.findByText("Giỏ hàng của bạn đang trống")).toBeInTheDocument();
    expect(screen.getByText("Gợi ý sản phẩm")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Tiếp tục mua sắm" })).toHaveAttribute("href", "/");
  });

  it("continues shopping at the last listing page when one is known", async () => {
    window.sessionStorage.setItem("shopsphere.lastListing", "/danh-muc/laptop?trang=2");
    await renderCart();
    expect(screen.getByRole("link", { name: "Tiếp tục mua sắm" })).toHaveAttribute("href", "/danh-muc/laptop?trang=2");
  });

  it("lists lines with variant, SKU, unit price, line total and the provisional subtotal", async () => {
    seed([{ productId: "p004" }, 2], [{ productId: "p022", variantSku: "LAV-00022-02" }, 1], [{ productId: "p008" }, 1]);
    await renderCart();
    expect(rows()).toHaveLength(3);
    const sale = within(rows()[0]);
    expect(sale.getByRole("link", { name: /Sạc nhanh Voltix/ })).toHaveAttribute("href", expect.stringContaining("/san-pham/"));
    expect(sale.getByText("449.000₫")).toBeInTheDocument();
    expect(sale.getByText(/590\.000₫/)).toBeInTheDocument();
    expect(sale.getByText("898.000₫")).toBeInTheDocument();
    expect(within(rows()[1]).getByText(/Kích cỡ: M/)).toBeInTheDocument();
    expect(within(rows()[1]).getByText(/Mã SKU: LAV-00022-02/)).toBeInTheDocument();
    expect(subtotal()).toBe("12.727.000₫");
    expect(screen.getByText("Tạm tính (4 sản phẩm)")).toBeInTheDocument();
    expect(screen.getByText(/Phí vận chuyển và mã giảm giá/)).toBeInTheDocument();
    expect(checkout()).toHaveAttribute("href", "/thanh-toan");
  });

  it("changes the quantity, persists it and recomputes totals", async () => {
    seed([{ productId: "p004" }, 1]);
    await renderCart();
    fireEvent.click(within(rows()[0]).getByRole("button", { name: "Tăng số lượng" }));
    expect(readCart()[0].quantity).toBe(2);
    await waitFor(() => expect(subtotal()).toBe("898.000₫"));
    const input = within(rows()[0]).getByRole("textbox", { name: "Số lượng cần mua" });
    fireEvent.change(input, { target: { value: "500" } });
    expect(readCart()[0].quantity).toBe(99);
    fireEvent.click(within(rows()[0]).getByRole("button", { name: "Giảm số lượng" }));
    expect(readCart()[0].quantity).toBe(98);
  });

  it("stops at available stock and says how many are left", async () => {
    seed([{ productId: "p010" }, 3]);
    await renderCart();
    expect(screen.queryByText("Chỉ còn 4 sản phẩm")).toBeNull();
    fireEvent.click(within(rows()[0]).getByRole("button", { name: "Tăng số lượng" }));
    expect(await screen.findByText("Chỉ còn 4 sản phẩm")).toBeInTheDocument();
    expect(within(rows()[0]).getByRole("button", { name: "Tăng số lượng" })).toBeDisabled();
    fireEvent.change(within(rows()[0]).getByRole("textbox", { name: "Số lượng cần mua" }), { target: { value: "9" } });
    expect(readCart()[0].quantity).toBe(4);
  });

  it("reduces a stored quantity above stock and persists the reduction", async () => {
    window.localStorage.setItem(CART_STORAGE_KEY, JSON.stringify([{ productId: "p010", quantity: 9 }]));
    await renderCart();
    expect(screen.getByText(/Chỉ còn 4 sản phẩm/)).toBeInTheDocument();
    await waitFor(() => expect(readCart()[0].quantity).toBe(4));
    expect(subtotal()).toBe("1.436.000₫");
  });

  it("removes a line with a toast and restores it with Hoàn tác", async () => {
    seed([{ productId: "p004" }, 2], [{ productId: "p008" }, 1]);
    await renderCart();
    fireEvent.click(screen.getByRole("button", { name: /Xóa Sạc nhanh Voltix.* khỏi giỏ hàng/ }));
    expect(rows()).toHaveLength(1);
    expect(readCart().map((l) => l.productId)).toEqual(["p008"]);
    expect(screen.getByText(/Đã xóa Sạc nhanh Voltix.* khỏi giỏ hàng/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Hoàn tác" }));
    await waitFor(() => expect(rows()).toHaveLength(2));
    expect(readCart().map((l) => `${l.productId}x${l.quantity}`)).toEqual(["p004x2", "p008x1"]);
    expect(screen.queryByRole("button", { name: "Hoàn tác" })).toBeNull();
  });

  it("shows the empty state after removing the last line, and undo brings the line back", async () => {
    seed([{ productId: "p004" }, 1]);
    await renderCart();
    fireEvent.click(screen.getByRole("button", { name: /Xóa .* khỏi giỏ hàng/ }));
    expect(await screen.findByText("Giỏ hàng của bạn đang trống")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Hoàn tác" }));
    await waitFor(() => expect(rows()).toHaveLength(1));
  });

  it("mutes unavailable lines, leaves them out of the subtotal and blocks checkout until they are removed", async () => {
    seed([{ productId: "p004" }, 1], [{ productId: "p007" }, 1]);
    window.localStorage.setItem(CART_STORAGE_KEY, JSON.stringify([...readCart(), { productId: "p999", quantity: 2 }]));
    await renderCart();
    expect(rows()).toHaveLength(3);
    expect(within(rows()[1]).getByText("Hết hàng")).toBeInTheDocument();
    expect(within(rows()[1]).getByText(/không được tính vào tạm tính/i)).toBeInTheDocument();
    expect(within(rows()[1]).queryByRole("group")).toBeNull();
    expect(within(rows()[2]).getByText("Sản phẩm không còn trong danh mục")).toBeInTheDocument();
    expect(subtotal()).toBe("449.000₫");
    expect(screen.getByText("Tạm tính (1 sản phẩm)")).toBeInTheDocument();
    expect(screen.getAllByText(/Có 2 sản phẩm không thể mua/).length).toBeGreaterThan(0);
    const buttons = screen.getAllByRole("button", { name: "Tiến hành thanh toán" });
    buttons.forEach((b) => expect(b).toBeDisabled());
    expect(screen.queryByRole("link", { name: "Tiến hành thanh toán" })).toBeNull();

    fireEvent.click(within(rows()[2]).getByRole("button", { name: /Xóa .* khỏi giỏ hàng/ }));
    fireEvent.click(within(rows()[1]).getByRole("button", { name: /Xóa Laptop gaming.* khỏi giỏ hàng/ }));
    await waitFor(() => expect(screen.getAllByRole("link", { name: "Tiến hành thanh toán" }).length).toBeGreaterThan(0));
  });

  it("disables checkout when every line is unavailable", async () => {
    seed([{ productId: "p007" }, 1]);
    await renderCart();
    expect(subtotal()).toBe("0₫");
    screen.getAllByRole("button", { name: "Tiến hành thanh toán" }).forEach((b) => expect(b).toBeDisabled());
  });

  it("follows changes made in another tab (storage event)", async () => {
    seed([{ productId: "p004" }, 1]);
    await renderCart();
    await act(async () => {
      window.localStorage.setItem(CART_STORAGE_KEY, JSON.stringify([{ productId: "p004", quantity: 3 }, { productId: "p008", quantity: 1 }]));
      window.dispatchEvent(new StorageEvent("storage", { key: CART_STORAGE_KEY }));
    });
    await waitFor(() => expect(rows()).toHaveLength(2));
    expect(screen.getByText("Tạm tính (4 sản phẩm)")).toBeInTheDocument();
  });

  it("never prints raw stock codes", async () => {
    seed([{ productId: "p007" }, 1], [{ productId: "p010" }, 1]);
    const { container } = render(<CartPage />);
    await waitFor(() => expect(screen.queryAllByTestId("cart-line")).toHaveLength(2));
    expect(container.textContent).not.toMatch(/OUT_OF_STOCK|LOW_STOCK|IN_STOCK/);
    expect(container.textContent).toMatch(/Sắp hết hàng/);
  });
});

describe("CartBadge", () => {
  it("counts the units of valid lines only", async () => {
    seed([{ productId: "p004" }, 2], [{ productId: "p007" }, 5], [{ productId: "p008" }, 1]);
    render(<CartBadge />);
    await waitFor(() => expect(screen.getByLabelText("3 sản phẩm trong giỏ")).toBeInTheDocument());
  });
  it("updates live when the cart changes", async () => {
    render(<CartBadge />);
    expect(await screen.findByLabelText("0 sản phẩm trong giỏ")).toBeInTheDocument();
    await act(async () => {
      addToCart({ productId: "p004" }, 2);
    });
    await waitFor(() => expect(screen.getByLabelText("2 sản phẩm trong giỏ")).toBeInTheDocument());
  });
});
