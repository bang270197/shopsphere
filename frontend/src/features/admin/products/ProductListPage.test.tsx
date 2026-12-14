import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { getProductBySlug } from "@/lib/api/catalog";
import { listAddresses } from "@/lib/api/identity";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { placeOrder } from "@/lib/api/orders";
import { createProduct } from "@/lib/api/productAdmin";
import { staffSignOut } from "@/lib/api/staff";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "@/lib/api/testkit";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { ProductListPage } from "./ProductListPage";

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

let fx: Fixture;
beforeEach(async () => {
  resetRouter("/admin/san-pham");
  search.current = new URLSearchParams();
  fx = await setup({ signedIn: false });
});
afterEach(teardown);

async function renderAs(role: "admin" | "staff", query = "") {
  await (role === "admin" ? signInAsAdmin() : signInAsStaff());
  search.current = new URLSearchParams(query);
  render(<ProductListPage />);
  await screen.findByRole("list", { name: "Sản phẩm" });
}

const rows = () => within(screen.getByRole("list", { name: "Sản phẩm" })).getAllByRole("listitem");
const rowOf = (id: string) => rows().find((r) => r.getAttribute("data-product-id") === id)!;

describe("the list", () => {
  it("shows a page of 20 with name, SKU, variants, category, price, stock status and visibility", async () => {
    await renderAs("admin");
    expect(rows()).toHaveLength(20);
    expect(screen.getByText("Đang hiển thị 20 / 40 sản phẩm")).toBeInTheDocument();
  });

  it("describes one product completely, with words instead of codes", async () => {
    const sale = PRODUCTS.find((p) => p.variants?.length && p.salePrice && p.stock > 20)!;
    await renderAs("admin", `q=${sale.sku}`);
    const row = rowOf(sale.id);
    expect(within(row).getByRole("link", { name: sale.name })).toHaveAttribute("href", `/admin/san-pham/${sale.id}`);
    expect(within(row).getByText(`SKU ${sale.sku}`)).toBeInTheDocument();
    expect(within(row).getByText(`${sale.variants!.length} biến thể`)).toBeInTheDocument();
    expect(within(row).getByText("Còn hàng")).toBeInTheDocument();
    expect(within(row).getByText("Đang hiển thị")).toBeInTheDocument();
    expect(within(row).getByText(/có thể bán/)).toBeInTheDocument();
    expect(screen.queryByText(/IN_STOCK|LOW_STOCK|OUT_OF_STOCK/)).not.toBeInTheDocument();
  });

  it("shows hidden products with their state, and the sale price struck beside the price", async () => {
    const created = (await (async () => { await signInAsAdmin(); return createProduct({ name: "Loa Aurora", brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", sku: "AUR-7", description: "d", specs: [], images: [{ alt: "a" }], price: 1_000_000, salePrice: 800_000, stock: 0 }); })());
    search.current = new URLSearchParams("q=AUR-7");
    render(<ProductListPage />);
    await screen.findByRole("list", { name: "Sản phẩm" });
    const row = rowOf(created.id);
    expect(within(row).getByText("800.000₫")).toBeInTheDocument();
    expect(within(row).getByText("1.000.000₫")).toBeInTheDocument();
    expect(within(row).getByText("Hết hàng")).toBeInTheDocument();
  });

  it("says so when nothing matches, and offers to clear the filters", async () => {
    await signInAsAdmin();
    search.current = new URLSearchParams("q=khongcosanpham");
    render(<ProductListPage />);
    expect(await screen.findByText("Không có sản phẩm phù hợp")).toBeInTheDocument();
    screen.getAllByRole("link", { name: "Xóa bộ lọc" }).forEach((a) => expect(a).toHaveAttribute("href", "/admin/san-pham"));
  });

  it("changes the address when a filter or the sort changes, and asks for the next page", async () => {
    await renderAs("admin");
    fireEvent.change(screen.getByLabelText("Tồn kho"), { target: { value: "OUT_OF_STOCK" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/san-pham?ton-kho=het-hang", { scroll: false });
    fireEvent.change(screen.getByLabelText("Sắp xếp"), { target: { value: "price-asc" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/san-pham?sap-xep=gia-tang", { scroll: false });
    fireEvent.change(screen.getByLabelText("Hiển thị"), { target: { value: "hidden" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/san-pham?hien-thi=an", { scroll: false });
    fireEvent.change(screen.getByLabelText("Danh mục"), { target: { value: "laptop" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/san-pham?danh-muc=laptop", { scroll: false });
    fireEvent.click(screen.getByRole("button", { name: /Xem thêm/ }));
    expect(router.replace).toHaveBeenLastCalledWith("/admin/san-pham?trang=2", { scroll: false });
  });

  it("types a search into the address after a short pause", async () => {
    await renderAs("admin");
    fireEvent.change(screen.getByLabelText("Tìm theo tên hoặc mã SKU"), { target: { value: "đắc nhân" } });
    await waitFor(() => expect(router.replace).toHaveBeenLastCalledWith("/admin/san-pham?q=%C4%91%E1%BA%AFc+nh%C3%A2n", { scroll: false }));
  });

  it("is driven by the address: category and subcategory, stock, visibility", async () => {
    await renderAs("admin", "danh-muc=laptop&nhom=laptop-gaming");
    const expected = PRODUCTS.filter((p) => p.subcategorySlug === "laptop-gaming").length;
    expect(rows()).toHaveLength(expected);
    expect(screen.getByLabelText("Danh mục con")).toHaveValue("laptop-gaming");
    expect(screen.getByText(`${expected} sản phẩm`)).toBeInTheDocument();
  });
});

describe("Admin", () => {
  it("has the add button and an edit and hide control per row", async () => {
    await renderAs("admin");
    expect(screen.getByRole("link", { name: "+ Thêm sản phẩm" })).toHaveAttribute("href", "/admin/san-pham/moi");
    const first = rows()[0];
    expect(within(first).getByRole("link", { name: /^Sửa sản phẩm/ })).toBeInTheDocument();
    expect(within(first).getByRole("button", { name: /^Ẩn sản phẩm/ })).toBeInTheDocument();
    expect(screen.queryByTestId("read-only-note")).not.toBeInTheDocument();
  });

  it("hides after a confirmation that states the active reservations; the row turns hidden, the storefront drops it; undo shows it again", async () => {
    await signInAsAdmin();
    const made = await createProduct({ name: "Loa Aurora", brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", sku: "AUR-8", description: "d", specs: [], images: [{ alt: "a" }], price: 1_000_000, stock: 10 });
    const { signIn } = await import("@/lib/api/identity");
    const { DEMO_PASSWORD, DEMO_USER } = await import("@/lib/mock/users");
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    const address = (await listAddresses())[0];
    await placeOrder({ lines: [{ productId: made.id, quantity: 2 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: "k-list-1" });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);

    search.current = new URLSearchParams("q=AUR-8");
    render(<ProductListPage />);
    await screen.findByRole("list", { name: "Sản phẩm" });
    fireEvent.click(within(rowOf(made.id)).getByRole("button", { name: "Ẩn sản phẩm Loa Aurora khỏi cửa hàng" }));
    const dialog = await screen.findByRole("dialog", { name: "Ẩn “Loa Aurora” khỏi cửa hàng?" });
    expect(within(dialog).getByTestId("hold-count")).toHaveTextContent("Hiện có 1 đơn đang giữ chỗ 2 sản phẩm.");
    fireEvent.click(within(dialog).getByRole("button", { name: "Ẩn khỏi cửa hàng" }));
    expect(await screen.findByText("Đã ẩn “Loa Aurora” khỏi cửa hàng")).toBeInTheDocument();
    await waitFor(() => expect(within(rowOf(made.id)).getByText("Đang ẩn")).toBeInTheDocument());
    expect(await getProductBySlug(made.slug)).toBeUndefined();
    expect(within(rowOf(made.id)).getByRole("button", { name: "Hiện sản phẩm Loa Aurora trên cửa hàng" })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Hoàn tác" }));
    await waitFor(() => expect(within(rowOf(made.id)).getByText("Đang hiển thị")).toBeInTheDocument());
    expect((await getProductBySlug(made.slug))?.id).toBe(made.id);
  });

  it("says there are no holds when there are none, and Hủy leaves the product alone", async () => {
    await renderAs("admin");
    const first = rows()[0];
    const name = first.querySelector("a")!.textContent!;
    fireEvent.click(within(first).getByRole("button", { name: /^Ẩn sản phẩm/ }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByTestId("hold-count")).toHaveTextContent("Hiện không có đơn nào đang giữ chỗ sản phẩm này.");
    fireEvent.click(within(dialog).getByRole("button", { name: "Giữ nguyên" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(within(rows()[0]).getByText("Đang hiển thị")).toBeInTheDocument();
    expect(name).toBeTruthy();
  });

  it("shows a hidden product with a Hiện control, and shows it straight away", async () => {
    await signInAsAdmin();
    const made = await createProduct({ name: "Loa Aurora", brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", sku: "AUR-9", description: "d", specs: [], images: [{ alt: "a" }], price: 1_000_000, stock: 10 });
    const { setProductVisibility } = await import("@/lib/api/productAdmin");
    await setProductVisibility(made.id, true);
    search.current = new URLSearchParams("hien-thi=an");
    render(<ProductListPage />);
    await screen.findByRole("list", { name: "Sản phẩm" });
    fireEvent.click(within(rowOf(made.id)).getByRole("button", { name: "Hiện sản phẩm Loa Aurora trên cửa hàng" }));
    expect(await screen.findByText("“Loa Aurora” đã hiện lại trên cửa hàng")).toBeInTheDocument();
    expect((await getProductBySlug(made.slug))?.id).toBe(made.id);
  });
});

describe("Staff without products.manage", () => {
  it("sees the list but no write control: no add button, no edit, no hide or show", async () => {
    await renderAs("staff");
    expect(rows()).toHaveLength(20);
    expect(screen.getByTestId("read-only-note")).toHaveTextContent("Bạn chỉ có quyền xem sản phẩm");
    expect(screen.queryByRole("link", { name: /Thêm sản phẩm/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^(Ẩn|Hiện) sản phẩm/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /^Sửa sản phẩm/ })).not.toBeInTheDocument();
    expect(within(rows()[0]).getByRole("link", { name: /^Xem sản phẩm/ })).toBeInTheDocument();
  });

  it("shows an error with a retry when the adapter refuses (no staff session)", async () => {
    await signInAsAdmin();
    await staffSignOut();
    render(<ProductListPage />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Không tải được danh sách sản phẩm");
    expect(screen.getByRole("button", { name: "Tải lại" })).toBeInTheDocument();
  });
});
