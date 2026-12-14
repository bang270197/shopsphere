import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { getProductBySlug, listProducts } from "@/lib/api/catalog";
import { CATALOG_STORAGE_KEY, getCatalogView, type CatalogDoc } from "@/lib/api/catalogStore";
import { createProduct, getProductAdmin } from "@/lib/api/productAdmin";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "@/lib/api/testkit";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { ProductFormPage, type ProductFormMode } from "./ProductFormPage";

const search = { current: new URLSearchParams() };
vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => pathnameRef.current, useSearchParams: () => search.current }));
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
  resetRouter("/admin/san-pham/moi");
  search.current = new URLSearchParams();
  fx = await setup({ signedIn: false });
});
afterEach(teardown);

async function open(mode: ProductFormMode, role: "admin" | "staff" = "admin") {
  await (role === "admin" ? signInAsAdmin() : signInAsStaff());
  render(<ProductFormPage mode={mode} />);
  await screen.findByRole("form", { name: mode.kind === "create" ? "Thêm sản phẩm" : /./ });
}

const byLabel = (label: string | RegExp) => {
  const found = screen.getAllByLabelText(label).filter((el) => /^(INPUT|SELECT|TEXTAREA)$/.test(el.tagName));
  if (found.length !== 1) throw new Error(`Expected one control labelled ${String(label)}, found ${found.length}`);
  return found[0] as HTMLInputElement;
};
const type = (label: string | RegExp, value: string) => fireEvent.change(byLabel(label), { target: { value } });
const movements = () => (JSON.parse(fx.storage.getItem(CATALOG_STORAGE_KEY) ?? "{}") as Partial<CatalogDoc>).movements ?? [];

function fillBasics() {
  type("Tên sản phẩm", "Tai nghe Aurora X1");
  type("Thương hiệu", "Aurora");
  type("Danh mục", "dien-tu-am-thanh");
  type("Danh mục con", "tai-nghe");
  type("Mô tả chi tiết", "Pin 30 giờ\nSạc nhanh");
  type("Giá bán", "1250000");
}

describe("create", () => {
  it("starts with a suggested SKU, one placeholder image, the upload help text and no stray errors", async () => {
    await open({ kind: "create" });
    expect(byLabel("Mã SKU")).toHaveValue("SP-00041");
    expect(screen.getByTestId("upload-help")).toHaveTextContent("chưa tải ảnh lên được");
    expect(screen.getByText("Ảnh minh họa có sẵn")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Thêm sản phẩm" })).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("follows the name with the slug until the slug is typed, and previews the storefront address", async () => {
    await open({ kind: "create" });
    type("Tên sản phẩm", "Tai nghe Đẹp");
    expect(byLabel("Đường dẫn")).toHaveValue("tai-nghe-dep");
    expect(screen.getByText("Địa chỉ trên cửa hàng: /san-pham/tai-nghe-dep")).toBeInTheDocument();
    type("Đường dẫn", "tu-chon");
    type("Tên sản phẩm", "Tên khác");
    expect(byLabel("Đường dẫn")).toHaveValue("tu-chon");
  });

  it("formats the price as it will read on the storefront, live, and shows the discount", async () => {
    await open({ kind: "create" });
    type("Giá bán", "1250000");
    expect(screen.getAllByText("1.250.000₫").length).toBeGreaterThan(0);
    type("Giá khuyến mãi", "1000000");
    expect(screen.getByText("Giảm 20%.")).toBeInTheDocument();
    expect(screen.getByText(/Đổi giá chỉ áp dụng cho đơn hàng đặt sau đó/)).toBeInTheDocument();
  });

  it("generates the combinations table from option groups, with suggested SKUs and a count", async () => {
    await open({ kind: "create" });
    type("Mã SKU", "aur-1");
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm nhóm phân loại" }));
    type("Tên nhóm 1", "Màu sắc");
    const colorInput = byLabel(/Thêm giá trị: Màu sắc/);
    fireEvent.change(colorInput, { target: { value: "Đen" } });
    fireEvent.keyDown(colorInput, { key: "Enter" });
    fireEvent.change(colorInput, { target: { value: "Bạc" } });
    fireEvent.keyDown(colorInput, { key: "Enter" });
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm nhóm phân loại" }));
    type("Tên nhóm 2", "Dung lượng");
    for (const value of ["128GB", "256GB", "512GB"]) {
      const box = byLabel(/Thêm giá trị: Dung lượng/);
      fireEvent.change(box, { target: { value } });
      fireEvent.keyDown(box, { key: "Enter" });
    }
    expect(screen.getByText("6 phân loại được tạo từ các nhóm trên")).toBeInTheDocument();
    const table = screen.getByRole("table");
    expect(within(table).getAllByRole("row")).toHaveLength(7);
    expect(within(table).getByLabelText("Mã SKU Đen / 128GB")).toHaveValue("AUR-1-DEN-128G");
    // removing a value takes its rows away
    fireEvent.click(screen.getByRole("button", { name: "Bỏ giá trị 512GB" }));
    expect(screen.getByText("4 phân loại được tạo từ các nhóm trên")).toBeInTheDocument();
    // the plain stock box is gone: stock is per variant now
    expect(screen.queryByLabelText("Tồn kho ban đầu")).not.toBeInTheDocument();
  });

  it("creates the product with variants and initial stock, then goes to its page; the storefront has it and a Khởi tạo movement exists", async () => {
    await open({ kind: "create" });
    fillBasics();
    type("Mã SKU", "AUR-0001");
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm nhóm phân loại" }));
    type("Tên nhóm 1", "Màu sắc");
    const box = byLabel(/Thêm giá trị: Màu sắc/);
    for (const value of ["Đen", "Bạc"]) {
      fireEvent.change(box, { target: { value } });
      fireEvent.keyDown(box, { key: "Enter" });
    }
    fireEvent.change(byLabel("Tồn kho ban đầu Đen"), { target: { value: "7" } });
    fireEvent.change(byLabel("Giá riêng Bạc"), { target: { value: "1350000" } });
    fireEvent.click(screen.getByRole("button", { name: "Thêm sản phẩm" }));

    await waitFor(() => expect(router.push).toHaveBeenCalledWith("/admin/san-pham/p041?moi=1"));
    const product = await getProductBySlug("tai-nghe-aurora-x1");
    expect(product).toMatchObject({ id: "p041", sku: "AUR-0001", description: "Pin 30 giờ\nSạc nhanh" });
    expect(product?.variants?.map((v) => [v.sku, v.price, v.stock])).toEqual([["AUR-0001-DEN", 1_250_000, 7], ["AUR-0001-BAC", 1_350_000, 0]]);
    expect((await listProducts({ q: "aurora" })).items).toHaveLength(1);
    expect(movements()).toEqual([expect.objectContaining({ sku: "AUR-0001-DEN", after: 7, reason: "INITIAL" })]);
    // the images got a default description
    expect(product?.images[0].alt).toBe("Tai nghe Aurora X1, ảnh 1");
  });

  it("creates a product without variants from the initial stock box", async () => {
    await open({ kind: "create" });
    fillBasics();
    type("Tồn kho ban đầu", "12");
    fireEvent.click(screen.getByRole("button", { name: "Thêm sản phẩm" }));
    await waitFor(() => expect(router.push).toHaveBeenCalled());
    expect(getCatalogView().productById.get("p041")?.stock).toBe(12);
    expect(movements()).toHaveLength(1);
  });

  it("marks every empty required field in Vietnamese, says how many, and focuses the first", async () => {
    await open({ kind: "create" });
    fireEvent.click(screen.getByRole("button", { name: "Thêm sản phẩm" }));
    const summary = await screen.findByText(/mục cần sửa/);
    expect(summary).toHaveTextContent("Có 6 mục cần sửa");
    expect(screen.getByText("Nhập tên sản phẩm.")).toBeInTheDocument();
    expect(screen.getByText("Nhập thương hiệu.")).toBeInTheDocument();
    expect(screen.getByText("Chọn danh mục cho sản phẩm.")).toBeInTheDocument();
    expect(screen.getByText("Nhập mô tả chi tiết cho sản phẩm.")).toBeInTheDocument();
    expect(screen.getByText(/Nhập giá bán là số nguyên/)).toBeInTheDocument();
    expect(byLabel("Tên sản phẩm")).toHaveAttribute("aria-invalid", "true");
    await waitFor(() => expect(byLabel("Tên sản phẩm")).toHaveFocus());
    expect(router.push).not.toHaveBeenCalled();
    // fixing a field clears just its error
    type("Tên sản phẩm", "Tai nghe");
    expect(screen.queryByText("Nhập tên sản phẩm.")).not.toBeInTheDocument();
    expect(screen.getByText("Nhập thương hiệu.")).toBeInTheDocument();
  });

  it("shows the SKU taken error on the SKU field, in Vietnamese, and keeps what was typed", async () => {
    await open({ kind: "create" });
    fillBasics();
    type("Mã SKU", PRODUCTS[0].sku.toLowerCase());
    fireEvent.click(screen.getByRole("button", { name: "Thêm sản phẩm" }));
    expect(await screen.findByText(/Mã SKU này đã được dùng cho một sản phẩm hoặc phân loại khác/)).toBeInTheDocument();
    expect(byLabel("Mã SKU")).toHaveAttribute("aria-invalid", "true");
    expect(byLabel("Tên sản phẩm")).toHaveValue("Tai nghe Aurora X1");
    expect(screen.queryByText(/SKU_TAKEN/)).not.toBeInTheDocument();
    expect(router.push).not.toHaveBeenCalled();
    await waitFor(() => expect(byLabel("Mã SKU")).toHaveFocus());
  });

  it("shows the slug taken error on the slug field", async () => {
    await open({ kind: "create" });
    fillBasics();
    type("Đường dẫn", PRODUCTS[3].slug);
    fireEvent.click(screen.getByRole("button", { name: "Thêm sản phẩm" }));
    expect(await screen.findByText("Đường dẫn này đã được dùng cho một sản phẩm khác. Hãy chọn đường dẫn khác.")).toBeInTheDocument();
    expect(byLabel("Đường dẫn")).toHaveAttribute("aria-invalid", "true");
  });

  it("shows a variant SKU taken error on its row", async () => {
    await open({ kind: "create" });
    fillBasics();
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm nhóm phân loại" }));
    type("Tên nhóm 1", "Màu sắc");
    const box = byLabel(/Thêm giá trị: Màu sắc/);
    fireEvent.change(box, { target: { value: "Đen" } });
    fireEvent.keyDown(box, { key: "Enter" });
    fireEvent.change(byLabel("Mã SKU Đen"), { target: { value: PRODUCTS[0].sku } });
    fireEvent.click(screen.getByRole("button", { name: "Thêm sản phẩm" }));
    const row = byLabel("Mã SKU Đen");
    await waitFor(() => expect(row).toHaveAttribute("aria-invalid", "true"));
    expect(within(row.closest("td")!).getByText(/đã được dùng/)).toBeInTheDocument();
  });

  it("builds image rows: a URL row, reorder, remove, and refuses a bad address", async () => {
    await open({ kind: "create" });
    fillBasics();
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm ảnh từ đường dẫn" }));
    expect(screen.getByText("Ảnh 2")).toBeInTheDocument();
    type("Đường dẫn ảnh", "not a url");
    fireEvent.click(screen.getByRole("button", { name: "Chuyển ảnh 2 lên trước" }));
    expect(within(screen.getAllByRole("listitem").find((li) => li.textContent?.includes("Ảnh 1") && li.textContent.includes("Ảnh chính"))!).getByLabelText("Đường dẫn ảnh")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Thêm sản phẩm" }));
    expect(await screen.findByText(/Đường dẫn ảnh phải bắt đầu bằng https/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Xóa ảnh 1" }));
    expect(screen.queryByLabelText("Đường dẫn ảnh")).not.toBeInTheDocument();
  });

  it("builds spec rows: add, edit, move, remove", async () => {
    await open({ kind: "create" });
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm dòng thông số" }));
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm dòng thông số" }));
    type("Tên thông số 1", "RAM");
    type("Giá trị 1", "16GB");
    type("Tên thông số 2", "Pin");
    type("Giá trị 2", "30 giờ");
    fireEvent.click(screen.getByRole("button", { name: "Chuyển dòng thông số 2 lên trên" }));
    expect(byLabel("Tên thông số 1")).toHaveValue("Pin");
    fireEvent.click(screen.getByRole("button", { name: "Xóa dòng thông số 1" }));
    expect(byLabel("Tên thông số 1")).toHaveValue("RAM");
    expect(screen.queryByLabelText("Tên thông số 2")).not.toBeInTheDocument();
  });
});

describe("unsaved changes", () => {
  it("does not warn on a clean form, and warns once something is typed: stay keeps the page, leave goes on", async () => {
    await open({ kind: "create" });
    const back = screen.getByRole("link", { name: /Danh sách sản phẩm/ });
    fireEvent.click(back);
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();

    type("Tên sản phẩm", "Đang gõ dở");
    expect(screen.getByText("Có thay đổi chưa lưu")).toBeInTheDocument();
    fireEvent.click(back);
    const dialog = await screen.findByRole("dialog", { name: "Thay đổi chưa được lưu" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Ở lại chỉnh sửa" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(byLabel("Tên sản phẩm")).toHaveValue("Đang gõ dở");

    fireEvent.click(back);
    fireEvent.click(await screen.findByRole("button", { name: "Rời đi, không lưu" }));
    expect(router.push).toHaveBeenCalledWith("/admin/san-pham");
  });

  it("asks the browser too when the page is closed or reloaded", async () => {
    await open({ kind: "create" });
    const clean = new Event("beforeunload", { cancelable: true });
    window.dispatchEvent(clean);
    expect(clean.defaultPrevented).toBe(false);
    type("Tên sản phẩm", "x");
    const dirty = new Event("beforeunload", { cancelable: true });
    window.dispatchEvent(dirty);
    expect(dirty.defaultPrevented).toBe(true);
  });
});

describe("edit", () => {
  async function seedEdit() {
    await signInAsAdmin();
    return createProduct({
      name: "Tai nghe Aurora X1", brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "tai-nghe", sku: "AUR-0001", description: "Mô tả", specs: [{ label: "Kết nối", value: "BT 5.3" }],
      images: [{ alt: "Ảnh 1" }], price: 1_250_000, salePrice: 1_100_000, variants: [{ sku: "AUR-0001-DEN", options: { "Màu sắc": "Đen" }, stock: 5 }, { sku: "AUR-0001-BAC", options: { "Màu sắc": "Bạc" }, stock: 3 }],
    });
  }

  it("loads the product: SKU read-only, variant SKUs fixed, stock shown as a figure, no brand row among the specs", async () => {
    const made = await seedEdit();
    render(<ProductFormPage mode={{ kind: "edit", id: made.id }} />);
    expect(await screen.findByRole("heading", { level: 1, name: "Tai nghe Aurora X1" })).toBeInTheDocument();
    expect(byLabel("Mã SKU")).toHaveAttribute("readonly");
    expect(byLabel("Mã SKU Đen")).toHaveAttribute("readonly");
    expect(byLabel("Tên thông số 1")).toHaveValue("Kết nối");
    expect(screen.queryByLabelText("Tên thông số 2")).not.toBeInTheDocument();
    expect(screen.getByText("Không đổi được sau khi tạo.", { exact: false }) ?? true).toBeTruthy();
    expect(screen.getAllByText("Điều chỉnh ở Tồn kho").length).toBe(2);
    expect(screen.getByTestId("product-status")).toHaveTextContent("Đang hiển thị");
  });

  it("saves a price change: toast, the form is clean again, the storefront has the new price", async () => {
    const made = await seedEdit();
    render(<ProductFormPage mode={{ kind: "edit", id: made.id }} />);
    await screen.findByRole("heading", { level: 1, name: made.name });
    type("Giá bán", "1500000");
    type("Giá khuyến mãi", "");
    expect(screen.getByText("Có thay đổi chưa lưu")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Lưu sản phẩm" }));
    expect(await screen.findByText("Đã lưu sản phẩm “Tai nghe Aurora X1”")).toBeInTheDocument();
    expect(screen.getByText("Chưa có thay đổi")).toBeInTheDocument();
    const stored = await getProductBySlug(made.slug);
    expect(stored?.price).toBe(1_500_000);
    expect(stored?.salePrice).toBeUndefined();
    expect(router.push).not.toHaveBeenCalled();
  });

  it("warns that a new slug breaks the old address", async () => {
    const made = await seedEdit();
    render(<ProductFormPage mode={{ kind: "edit", id: made.id }} />);
    await screen.findByRole("heading", { level: 1, name: made.name });
    type("Đường dẫn", "ten-moi");
    expect(screen.getByText(/Đổi đường dẫn sẽ làm liên kết cũ \/san-pham\/tai-nghe-aurora-x1 không còn mở được/)).toBeInTheDocument();
  });

  it("hides and shows from the page; the dialog states the holds", async () => {
    const made = await seedEdit();
    render(<ProductFormPage mode={{ kind: "edit", id: made.id }} />);
    await screen.findByRole("heading", { level: 1, name: made.name });
    fireEvent.click(screen.getByRole("button", { name: "Ẩn khỏi cửa hàng" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByTestId("hold-count")).toHaveTextContent("Hiện không có đơn nào");
    fireEvent.click(within(dialog).getByRole("button", { name: "Ẩn khỏi cửa hàng" }));
    await waitFor(() => expect(screen.getByTestId("product-status")).toHaveTextContent("Đang ẩn"));
    expect(await getProductBySlug(made.slug)).toBeUndefined();
    fireEvent.click(screen.getByRole("button", { name: "Hiện trên cửa hàng" }));
    await waitFor(() => expect(screen.getByTestId("product-status")).toHaveTextContent("Đang hiển thị"));
    expect((await getProductAdmin(made.id)).hidden).toBe(false);
  });

  it("lets a variant be switched off but not removed once an order contains it (the value cannot be dropped)", async () => {
    const made = await seedEdit();
    const { signIn } = await import("@/lib/api/identity");
    const { DEMO_PASSWORD, DEMO_USER } = await import("@/lib/mock/users");
    const { listAddresses } = await import("@/lib/api/identity");
    const { placeOrder } = await import("@/lib/api/orders");
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    await placeOrder({ lines: [{ productId: made.id, variantSku: "AUR-0001-BAC", quantity: 1 }], addressId: (await listAddresses())[0].id, paymentMethod: "COD", idempotencyKey: "k-form-1" });
    render(<ProductFormPage mode={{ kind: "edit", id: made.id }} />);
    await screen.findByRole("heading", { level: 1, name: made.name });
    expect(screen.getByRole("button", { name: "Bỏ giá trị Bạc" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Bỏ giá trị Đen" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Xóa nhóm Màu sắc" })).toBeDisabled();
    expect(screen.getByText(/Có trong 1 đơn/)).toBeInTheDocument();
    // deactivate Bạc and save
    fireEvent.click(byLabel("Đang bán phân loại Bạc"));
    fireEvent.click(screen.getByRole("button", { name: "Lưu sản phẩm" }));
    expect(await screen.findByText(/Đã lưu sản phẩm/)).toBeInTheDocument();
    expect((await getProductBySlug(made.slug))?.variants?.map((v) => v.sku)).toEqual(["AUR-0001-DEN"]);
  });

  it("says the product is gone for an unknown id", async () => {
    await open({ kind: "edit", id: "p999" }).catch(() => undefined);
    expect(await screen.findByText("Không tìm thấy sản phẩm")).toBeInTheDocument();
  });
});

describe("Staff without products.manage", () => {
  it("cannot open the create form", async () => {
    await signInAsStaff();
    render(<ProductFormPage mode={{ kind: "create" }} />);
    expect(await screen.findByText("Bạn chỉ có quyền xem sản phẩm này")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Thêm sản phẩm" })).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Tên sản phẩm")).not.toBeInTheDocument();
  });

  it("sees the product read-only: every field disabled, no save bar, no add, remove, move or hide controls", async () => {
    await signInAsAdmin();
    const made = await createProduct({ name: "Loa Aurora", brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", sku: "AUR-5", description: "d", specs: [{ label: "RAM", value: "1" }], images: [{ alt: "a" }], price: 1_000_000, variants: [{ sku: "AUR-5-A", options: { Màu: "Đen" }, stock: 1 }] });
    const { staffSignOut } = await import("@/lib/api/staff");
    await staffSignOut();
    await signInAsStaff();
    render(<ProductFormPage mode={{ kind: "edit", id: made.id }} />);
    expect(await screen.findByRole("heading", { level: 1, name: "Loa Aurora" })).toBeInTheDocument();
    expect(screen.getByTestId("read-only-note")).toBeInTheDocument();
    const form = screen.getByRole("form");
    for (const control of form.querySelectorAll("input, select, textarea")) expect(control).toBeDisabled();
    expect(screen.queryByRole("button", { name: /Lưu sản phẩm|Thêm sản phẩm/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^\+ /})).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Xóa|Chuyển|Bỏ giá trị|Ẩn khỏi|Hiện trên/ })).not.toBeInTheDocument();
    expect(screen.queryByText(/FORBIDDEN/)).not.toBeInTheDocument();
  });

  it("and the adapter refuses a forced save with FORBIDDEN even if the UI were bypassed", async () => {
    await signInAsAdmin();
    const made = await createProduct({ name: "Loa Aurora", brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", sku: "AUR-5", description: "d", specs: [], images: [{ alt: "a" }], price: 1_000_000, stock: 1 });
    const { staffSignOut } = await import("@/lib/api/staff");
    await staffSignOut();
    await signInAsStaff();
    const { updateProduct } = await import("@/lib/api/productAdmin");
    await expect(updateProduct(made.id, { name: "Hack", brand: "A", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", description: "d", specs: [], images: [{ alt: "a" }], price: 5_000 })).rejects.toMatchObject({ code: "FORBIDDEN" });
    await act(async () => undefined);
  });
});
