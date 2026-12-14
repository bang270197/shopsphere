import { act, fireEvent, render, screen, within } from "@testing-library/react";
import { beforeEach, describe, expect, it } from "vitest";
import { CART_STORAGE_KEY, readCart } from "@/features/cart/cartStore";
import { CartBadge } from "@/features/cart/CartBadge";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { formatVnd } from "@/lib/format";
import { ProductDetail } from "./ProductDetail";

const byId = (id: string) => PRODUCTS.find((p) => p.id === id)!;
const phone = byId("p001");
const dress = byId("p022");
const plain = byId("p008");
const soldOutLaptop = byId("p007");

function setup(product = phone) {
  const slides = product.images.map((img, i) => <div key={i}>{img.alt}</div>);
  return render(
    <>
      <CartBadge />
      <ProductDetail product={product} slides={slides} highlights={[{ label: "CPU", value: "Core i5" }]} />
    </>,
  );
}

const addButtons = () => screen.getAllByRole("button", { name: /^(Thêm vào giỏ hàng|Hết hàng)$/ });
const chip = (name: string) => screen.getByRole("button", { name: new RegExp(`^${name}(\\s*\\(|$)`) });

beforeEach(() => window.localStorage.clear());

describe("ProductDetail with variants", () => {
  it("asks for a choice instead of defaulting, and adds nothing", () => {
    setup();
    fireEvent.click(addButtons()[0]);
    expect(screen.getByRole("alert")).toHaveTextContent("Vui lòng chọn màu sắc, dung lượng");
    expect(readCart()).toEqual([]);
  });

  it("updates price, SKU and stock when a variant is chosen", () => {
    setup();
    expect(screen.getByTestId("sku")).toHaveTextContent(phone.sku);
    fireEvent.click(chip("Bạc"));
    fireEvent.click(chip("512GB"));
    const variant = phone.variants![3];
    expect(screen.getByTestId("sku")).toHaveTextContent(variant.sku);
    expect(screen.getAllByText(formatVnd(variant.salePrice!)).length).toBeGreaterThan(0);
    expect(screen.getByTestId("stock-status")).toHaveTextContent("Còn hàng");
  });

  it("adds the chosen variant with quantity, persists it and updates the header badge and toast", () => {
    setup();
    fireEvent.click(chip("Bạc"));
    fireEvent.click(chip("256GB"));
    fireEvent.click(screen.getByRole("button", { name: "Tăng số lượng" }));
    fireEvent.click(addButtons()[0]);
    const sku = phone.variants![2].sku;
    expect(readCart()).toEqual([{ productId: phone.id, variantSku: sku, quantity: 2 }]);
    expect(JSON.parse(window.localStorage.getItem(CART_STORAGE_KEY)!)).toHaveLength(1);
    expect(screen.getByLabelText("2 sản phẩm trong giỏ")).toBeInTheDocument();
    const toast = screen.getByRole("status");
    expect(within(toast).getByText("Đã thêm vào giỏ hàng")).toBeInTheDocument();
    expect(within(toast).getByRole("link", { name: "Xem giỏ hàng" })).toHaveAttribute("href", "/gio-hang");
  });

  it("merges the same variant into one line and keeps different variants apart", () => {
    setup();
    fireEvent.click(chip("Bạc"));
    fireEvent.click(chip("256GB"));
    fireEvent.click(addButtons()[0]);
    fireEvent.click(addButtons()[0]);
    fireEvent.click(chip("512GB"));
    fireEvent.click(addButtons()[0]);
    const lines = readCart();
    expect(lines).toHaveLength(2);
    expect(lines.find((l) => l.variantSku === phone.variants![2].sku)?.quantity).toBe(2);
  });
});

describe("ProductDetail stock handling", () => {
  it("disables a sold-out size and shows low stock for the product", () => {
    setup(dress);
    expect(chip("XL")).toBeDisabled();
    expect(chip("M")).toBeEnabled();
    fireEvent.click(chip("M"));
    expect(screen.getByTestId("stock-status")).toHaveTextContent("Sắp hết hàng");
  });

  it("never lets the quantity exceed stock", () => {
    setup(dress);
    fireEvent.click(chip("M")); // stock 2
    const plus = screen.getByRole("button", { name: "Tăng số lượng" });
    fireEvent.click(plus);
    fireEvent.click(plus);
    expect(screen.getByRole("textbox", { name: "Số lượng cần mua" })).toHaveValue("2");
    expect(plus).toBeDisabled();
    fireEvent.change(screen.getByRole("textbox", { name: "Số lượng cần mua" }), { target: { value: "50" } });
    expect(screen.getByRole("textbox", { name: "Số lượng cần mua" })).toHaveValue("2");
  });

  it("reduces the quantity when a variant with less stock is chosen", () => {
    setup(dress);
    const input = screen.getByRole("textbox", { name: "Số lượng cần mua" });
    fireEvent.click(chip("M")); // stock 2
    fireEvent.change(input, { target: { value: "2" } });
    expect(input).toHaveValue("2");
    fireEvent.click(chip("L")); // stock 1
    expect(input).toHaveValue("1");
  });

  it("stops at the stock when the cart already holds some", () => {
    setup(dress);
    fireEvent.click(chip("M")); // stock 2
    fireEvent.change(screen.getByRole("textbox", { name: "Số lượng cần mua" }), { target: { value: "2" } });
    fireEvent.click(addButtons()[0]);
    fireEvent.click(addButtons()[0]);
    expect(readCart()[0].quantity).toBe(2);
    expect(screen.getByRole("alert")).toHaveTextContent("bằng số lượng còn trong kho");
  });

  it("shows Hết hàng and disables add to cart and quantity when sold out", () => {
    setup(soldOutLaptop);
    expect(screen.getByTestId("stock-status")).toHaveTextContent("Hết hàng");
    for (const b of addButtons()) expect(b).toBeDisabled();
    expect(screen.getByRole("button", { name: "Tăng số lượng" })).toBeDisabled();
    expect(screen.getByRole("textbox", { name: "Số lượng cần mua" })).toBeDisabled();
  });
});

describe("ProductDetail without variants", () => {
  it("adds straight away with no variant identity", () => {
    setup(plain);
    expect(screen.queryByRole("group", { name: /Màu sắc/ })).not.toBeInTheDocument();
    act(() => {
      fireEvent.click(addButtons()[0]);
    });
    expect(readCart()).toEqual([{ productId: plain.id, quantity: 1 }]);
    expect(screen.getByTestId("sku")).toHaveTextContent(plain.sku);
  });
});
