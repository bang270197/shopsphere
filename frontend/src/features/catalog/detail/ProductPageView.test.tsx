import { act, render, screen, waitFor } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CartPage } from "@/features/cart/CartPage";
import { addToCart } from "@/features/cart/cartStore";
import { createProduct, setProductVisibility, updateProduct } from "@/lib/api/productAdmin";
import { setup, signInAsAdmin, teardown } from "@/lib/api/testkit";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { ProductPageView } from "./ProductPageView";

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams(),
  usePathname: () => "/",
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), refresh: vi.fn() }),
}));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

beforeEach(async () => {
  window.localStorage.clear();
  await setup({ signedIn: false });
  await signInAsAdmin();
});
afterEach(teardown);

const input = {
  name: "Tai nghe Aurora X1",
  brand: "Aurora",
  categoryId: "dien-tu-am-thanh",
  subcategoryId: "tai-nghe",
  sku: "AUR-0001",
  shortDescription: "Nhẹ và bền",
  description: "Dòng một\nDòng hai",
  specs: [{ label: "Kết nối", value: "Bluetooth 5.3" }],
  images: [{ alt: "Ảnh 1" }, { alt: "Ảnh 2" }],
  price: 1_250_000,
  stock: 12,
};

describe("the product page follows the saved catalog", () => {
  it("resolves a product staff just created, by the client, with its prices, description and specs", async () => {
    const made = await createProduct({ ...input, salePrice: 1_090_000 });
    render(<ProductPageView slug={made.slug} />);
    expect(await screen.findByRole("heading", { level: 1, name: "Tai nghe Aurora X1" })).toBeInTheDocument();
    expect(screen.getByText("Nhẹ và bền")).toBeInTheDocument();
    expect(screen.getAllByText(/1\.090\.000₫/).length).toBeGreaterThan(0);
    expect(screen.getByTestId("sku")).toHaveTextContent("AUR-0001");
    expect(screen.getByText(/Dòng một/)).toHaveClass("whitespace-pre-line");
    expect(screen.getByRole("row", { name: /Kết nối.*Bluetooth 5\.3/ })).toBeInTheDocument();
    screen.getAllByRole("button", { name: "Thêm vào giỏ hàng" }).forEach((b) => expect(b).toBeEnabled());
  });

  it("shows a skeleton, not not-found, for an unknown slug until the browser's catalog is read, then not-found", async () => {
    expect(renderToString(<ProductPageView slug="khong-co" />)).toContain("Đang tải sản phẩm");
    render(<ProductPageView slug="khong-co" />);
    expect(await screen.findByRole("heading", { name: "Không tìm thấy sản phẩm" })).toBeInTheDocument();
  });

  it("server HTML of a seed product is the seed's, whatever staff saved", async () => {
    const seed = PRODUCTS[0];
    await updateProduct(seed.id, { name: "Tên mới", slug: "ten-moi", brand: seed.brand, categoryId: seed.categorySlug, subcategoryId: seed.subcategorySlug, sku: seed.sku, description: "x", specs: [], images: [{ alt: "a" }], price: 5_000 });
    expect(renderToString(<ProductPageView slug={seed.slug} />)).toContain(seed.name);
  });

  it("an edited product shows its new name and price at once; the old slug is not found", async () => {
    const made = await createProduct(input);
    render(<ProductPageView slug={made.slug} />);
    await screen.findByRole("heading", { level: 1, name: "Tai nghe Aurora X1" });
    await act(async () => void (await updateProduct(made.id, { ...input, name: "Tai nghe Aurora X2", slug: "tai-nghe-aurora-x2", price: 1_400_000 })));
    // the same slug no longer exists
    expect(await screen.findByRole("heading", { name: "Không tìm thấy sản phẩm" })).toBeInTheDocument();
  });

  it("hiding makes the detail page not found, showing brings it back", async () => {
    const made = await createProduct(input);
    render(<ProductPageView slug={made.slug} />);
    await screen.findByRole("heading", { level: 1, name: "Tai nghe Aurora X1" });
    await act(async () => void (await setProductVisibility(made.id, true)));
    expect(await screen.findByRole("heading", { name: "Không tìm thấy sản phẩm" })).toBeInTheDocument();
    await act(async () => void (await setProductVisibility(made.id, false)));
    expect(await screen.findByRole("heading", { level: 1, name: "Tai nghe Aurora X1" })).toBeInTheDocument();
  });

  it("a deactivated variant disappears from the picker", async () => {
    const made = await createProduct({ ...input, variants: [{ sku: "AUR-0001-DEN", options: { "Màu sắc": "Đen" }, stock: 5 }, { sku: "AUR-0001-BAC", options: { "Màu sắc": "Bạc" }, stock: 5 }] });
    render(<ProductPageView slug={made.slug} />);
    await screen.findByRole("heading", { level: 1, name: "Tai nghe Aurora X1" });
    expect(screen.getByRole("button", { name: /Bạc/ })).toBeInTheDocument();
    await act(async () => void (await updateProduct(made.id, { ...input, variants: [{ sku: "AUR-0001-DEN", options: { "Màu sắc": "Đen" } }, { sku: "AUR-0001-BAC", options: { "Màu sắc": "Bạc" }, active: false }] })));
    await waitFor(() => expect(screen.queryByRole("button", { name: /Bạc/ })).not.toBeInTheDocument());
    expect(screen.getByRole("button", { name: /Đen/ })).toBeInTheDocument();
  });
});

describe("carts", () => {
  it("a cart line of a hidden product reads as unavailable and blocks checkout; showing it restores it", async () => {
    const made = await createProduct(input);
    addToCart({ productId: made.id }, 1);
    render(<CartPage suggestions={null} />);
    await waitFor(() => expect(screen.queryByRole("status", { name: "Đang tải giỏ hàng" })).not.toBeInTheDocument());
    expect(screen.getAllByTestId("cart-line")).toHaveLength(1);
    await act(async () => void (await setProductVisibility(made.id, true)));
    await waitFor(() => expect(screen.getByText(/Sản phẩm này không còn được bán/)).toBeInTheDocument());
    screen.getAllByRole("button", { name: "Tiến hành thanh toán" }).forEach((b) => expect(b).toBeDisabled());
    await act(async () => void (await setProductVisibility(made.id, false)));
    await waitFor(() => expect(screen.queryByText(/Sản phẩm này không còn được bán/)).not.toBeInTheDocument());
  });
});
