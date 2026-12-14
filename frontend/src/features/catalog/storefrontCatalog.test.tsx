import { act, render, screen, waitFor, within } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MegaMenu } from "@/components/MegaMenu";
import { FeaturedProducts } from "@/components/home/FeaturedProducts";
import { CartPage } from "@/features/cart/CartPage";
import { addToCart } from "@/features/cart/cartStore";
import { createCategory, resetCatalogToSeed, setCategoryVisibility, updateCategory } from "@/lib/api/catalogAdmin";
import { setup, signInAsAdmin, teardown } from "@/lib/api/testkit";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { ProductBreadcrumb, ProductGate, RelatedProducts } from "./detail/ProductPageParts";
import { ListingBody } from "./listing/ListingBody";
import { parseListingParams } from "./listing-url";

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

const laptops = PRODUCTS.filter((p) => p.categorySlug === "laptop");
const category = (slug: string, query: Record<string, string> = {}) => <ListingBody basePath={`/danh-muc/${slug}`} state={parseListingParams(query)} pageCategorySlug={slug} />;
const search = (query: Record<string, string> = {}) => <ListingBody basePath="/tim-kiem" state={parseListingParams(query)} />;

describe("the storefront follows the saved catalog", () => {
  it("menu: a hidden category leaves the mega menu, a new one joins it, and reset brings the seed back", async () => {
    render(<MegaMenu />);
    const links = () => screen.getAllByRole("link", { hidden: true }).map((a) => a.getAttribute("href"));
    expect(links()).toContain("/danh-muc/laptop");
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    expect(links()).not.toContain("/danh-muc/laptop");
    expect(links()).not.toContain("/danh-muc/laptop?nhom=laptop-gaming");
    await act(async () => void (await createCategory({ name: "Thể thao" })));
    expect(links()).toContain("/danh-muc/the-thao");
    await act(async () => void (await resetCatalogToSeed()));
    expect(links()).toContain("/danh-muc/laptop");
    expect(links()).not.toContain("/danh-muc/the-thao");
  });

  it("menu: a hidden subcategory disappears but its siblings stay", async () => {
    render(<MegaMenu />);
    await act(async () => void (await setCategoryVisibility("laptop-gaming", true)));
    const links = screen.getAllByRole("link", { hidden: true }).map((a) => a.getAttribute("href"));
    expect(links).not.toContain("/danh-muc/laptop?nhom=laptop-gaming");
    expect(links).toContain("/danh-muc/laptop?nhom=laptop-van-phong");
  });

  it("listing: a category page turns into not-found when the category is hidden and back when shown", async () => {
    render(category("laptop"));
    expect(screen.getByRole("heading", { level: 1, name: "Laptop" })).toBeInTheDocument();
    expect(screen.getAllByRole("article")).toHaveLength(laptops.length);
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    expect(screen.getByRole("heading", { level: 1, name: "Không tìm thấy danh mục" })).toBeInTheDocument();
    expect(screen.queryAllByRole("article")).toHaveLength(0);
    await act(async () => void (await setCategoryVisibility("laptop", false)));
    expect(screen.getByRole("heading", { level: 1, name: "Laptop" })).toBeInTheDocument();
  });

  it("listing and breadcrumb: a renamed category and a new slug are reflected; the old slug is not found", async () => {
    await act(async () => void (await updateCategory("laptop", { name: "Máy tính xách tay", slug: "may-tinh-xach-tay" })));
    const old = render(category("laptop"));
    expect(screen.getByRole("heading", { level: 1, name: "Không tìm thấy danh mục" })).toBeInTheDocument();
    old.unmount();
    render(category("may-tinh-xach-tay"));
    expect(screen.getByRole("heading", { level: 1, name: "Máy tính xách tay" })).toBeInTheDocument();
    const trail = screen.getByRole("navigation", { name: "Đường dẫn" });
    expect(within(trail).getByText("Máy tính xách tay")).toHaveAttribute("aria-current", "page");
    expect(screen.getAllByRole("article")).toHaveLength(laptops.length);
    // the subcategory chips link under the new slug
    expect(screen.getByRole("link", { name: "Laptop gaming" })).toHaveAttribute("href", "/danh-muc/may-tinh-xach-tay?nhom=laptop-gaming");
  });

  it("listing: a category created by staff has a page (empty until it has products)", async () => {
    await act(async () => void (await createCategory({ name: "Thể thao & dã ngoại" })));
    render(category("the-thao-da-ngoai"));
    expect(screen.getByRole("heading", { level: 1, name: "Thể thao & dã ngoại" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Không có sản phẩm phù hợp" })).toBeInTheDocument();
  });

  it("search and facets: hidden products are not listed or counted", async () => {
    render(search({ q: "laptop" }));
    const before = screen.getAllByRole("article").length;
    expect(before).toBeGreaterThan(0);
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    const names = screen.queryAllByRole("article").map((a) => a.textContent ?? "");
    for (const p of laptops) expect(names.some((n) => n.includes(p.name))).toBe(false);
    expect(screen.queryByRole("link", { name: /^Laptop \(/ })).not.toBeInTheDocument();
  });

  it("detail: a product of a hidden category is not found; its breadcrumb and related strip follow the catalog", async () => {
    const product = laptops[0];
    render(
      <ProductGate slug={product.slug}>
        <ProductBreadcrumb slug={product.slug} name={product.name} />
        <RelatedProducts slug={product.slug} />
        <p>nội dung sản phẩm</p>
      </ProductGate>,
    );
    expect(screen.getByText("nội dung sản phẩm")).toBeInTheDocument();
    expect(within(screen.getByRole("navigation", { name: "Đường dẫn" })).getByRole("link", { name: "Laptop" })).toHaveAttribute("href", "/danh-muc/laptop");
    await act(async () => void (await updateCategory("laptop", { slug: "may-tinh" })));
    expect(within(screen.getByRole("navigation", { name: "Đường dẫn" })).getByRole("link", { name: "Laptop" })).toHaveAttribute("href", "/danh-muc/may-tinh");
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    expect(screen.getByRole("heading", { name: "Không tìm thấy sản phẩm" })).toBeInTheDocument();
    expect(screen.queryByText("nội dung sản phẩm")).not.toBeInTheDocument();
  });

  it("home: hidden products leave the featured strip", async () => {
    render(<FeaturedProducts />);
    const featuredLaptop = PRODUCTS.find((p) => p.categorySlug === "laptop" && p.featured)!;
    expect(screen.getByRole("link", { name: featuredLaptop.name })).toBeInTheDocument();
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    expect(screen.queryByRole("link", { name: featuredLaptop.name })).not.toBeInTheDocument();
  });

  it("server HTML is always the seed, so hydration cannot mismatch whatever staff saved", async () => {
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    const html = renderToString(category("laptop"));
    expect(html).toContain("Laptop gaming");
    expect(html).not.toContain("Không tìm thấy danh mục");
    expect(renderToString(<MegaMenu />)).toContain("/danh-muc/laptop");
  });
});

describe("carts and orders keep working", () => {
  it("a cart line of a hidden category reads as unavailable and blocks checkout; showing it again restores the line", async () => {
    const product = laptops.find((p) => !p.variants && p.stock >= 5)!;
    addToCart({ productId: product.id }, 1);
    render(<CartPage suggestions={null} />);
    await waitFor(() => expect(screen.queryByRole("status", { name: "Đang tải giỏ hàng" })).not.toBeInTheDocument());
    expect(screen.getAllByTestId("cart-line")).toHaveLength(1);
    expect(screen.queryByText(/không còn được bán/)).not.toBeInTheDocument();
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    await waitFor(() => expect(screen.getByText(/Sản phẩm này không còn được bán/)).toBeInTheDocument());
    screen.getAllByRole("button", { name: "Tiến hành thanh toán" }).forEach((b) => expect(b).toBeDisabled());
    await act(async () => void (await setCategoryVisibility("laptop", false)));
    await waitFor(() => expect(screen.queryByText(/Sản phẩm này không còn được bán/)).not.toBeInTheDocument());
  });
});
