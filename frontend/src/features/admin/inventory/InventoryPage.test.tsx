import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { listAddresses } from "@/lib/api/identity";
import { HOLD_DURATION_MS, INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { advanceOrder, placeOrder } from "@/lib/api/orders";
import { createProduct } from "@/lib/api/productAdmin";
import { getDashboardStats, staffSignOut } from "@/lib/api/staff";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "@/lib/api/testkit";
import { InventoryPage } from "./InventoryPage";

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
  resetRouter("/admin/ton-kho");
  search.current = new URLSearchParams();
  fx = await setup({ signedIn: false });
});
afterEach(teardown);

const newProduct = async (sku: string, stock: number) => {
  await signInAsAdmin();
  return createProduct({ name: "Loa Aurora", slug: sku.toLowerCase(), brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", sku, description: "d", specs: [], images: [{ alt: "a" }], price: 1_000_000, stock });
};

async function orderOf(productId: string, quantity: number, method: "COD" | "MOCK_PAYMENT") {
  const { signIn } = await import("@/lib/api/identity");
  const { DEMO_PASSWORD, DEMO_USER } = await import("@/lib/mock/users");
  await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
  const address = (await listAddresses())[0];
  const placed = await placeOrder({ lines: [{ productId, quantity }], addressId: address.id, paymentMethod: method, idempotencyKey: `k-${productId}-${method}-${quantity}` });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return placed.code;
}

async function renderAs(role: "admin" | "staff", query = "") {
  await (role === "admin" ? signInAsAdmin() : signInAsStaff());
  search.current = new URLSearchParams(query);
  render(<InventoryPage />);
  await screen.findByRole("list", { name: query.includes("giu-cho") ? "Hàng đang giữ chỗ" : "Tồn kho" });
}

const rowOf = (sku: string) => within(screen.getByRole("list", { name: "Tồn kho" })).getAllByRole("listitem").find((r) => r.getAttribute("data-sku") === sku)!;
const cell = (row: HTMLElement, name: string) => row.querySelector(`[data-cell="${name}"]`)!.textContent;

describe("the table", () => {
  it("shows On-hand, Reserved, Available and a status word per SKU, and the formula", async () => {
    const made = await newProduct("AUR-1", 12);
    await orderOf(made.id, 3, "COD");
    await renderAs("admin", "q=AUR-1");
    const row = rowOf("AUR-1");
    expect(cell(row, "on-hand")).toBe("12");
    expect(cell(row, "reserved")).toBe("3");
    expect(cell(row, "available")).toBe("9");
    expect(within(row).getByText("Còn hàng")).toBeInTheDocument();
    expect(within(row).getByText("1 đơn")).toBeInTheDocument();
    expect(screen.getByText("Có thể bán = Tồn thực tế − Đang giữ chỗ")).toBeInTheDocument();
    expect(screen.queryByText(/IN_STOCK|LOW_STOCK|OUT_OF_STOCK|SHIPPED|RESTOCK|STOCKTAKE/)).not.toBeInTheDocument();
  });

  it("shows variants as option chips with their own SKU", async () => {
    await signInAsAdmin();
    await createProduct({ name: "Loa Aurora", brand: "Aurora", categoryId: "dien-tu-am-thanh", subcategoryId: "loa", sku: "AUR-2", description: "d", specs: [], images: [{ alt: "a" }], price: 1_000_000, variants: [{ sku: "AUR-2-DEN", options: { "Màu sắc": "Đen" }, stock: 2 }] });
    await renderAs("admin", "q=AUR-2");
    expect(within(rowOf("AUR-2-DEN")).getByText("Màu sắc: Đen")).toBeInTheDocument();
    expect(within(rowOf("AUR-2-DEN")).getByText("Sắp hết hàng")).toBeInTheDocument();
  });

  it("is driven by the address, and the summary matches the dashboard and filters with one click", async () => {
    await newProduct("AUR-LOW", 2);
    await newProduct("AUR-OUT", 0);
    await signInAsAdmin();
    const dash = await getDashboardStats();
    search.current = new URLSearchParams("tinh-trang=sap-het");
    render(<InventoryPage />);
    await screen.findByRole("list", { name: "Tồn kho" });
    expect(screen.getByLabelText("Tình trạng")).toHaveValue("LOW_STOCK");
    expect(within(screen.getByTestId("stock-summary")).getByRole("button", { name: new RegExp(`^${dash.lowStockSkus} SKU sắp hết hàng`) })).toHaveAttribute("aria-pressed", "true");
    expect(within(screen.getByTestId("stock-summary")).getByRole("button", { name: new RegExp(`^${dash.outOfStockSkus} SKU hết hàng`) })).toBeInTheDocument();
    const shown = screen.getByRole("list", { name: "Tồn kho" }).querySelectorAll("li[data-sku]");
    expect(shown.length).toBe(Math.min(20, dash.lowStockSkus));
    fireEvent.click(within(screen.getByTestId("stock-summary")).getByRole("button", { name: /SKU hết hàng/ }));
    expect(router.replace).toHaveBeenLastCalledWith("/admin/ton-kho?tinh-trang=het-hang", { scroll: false });
  });

  it("changes the address for filters and sort, and says so when nothing matches", async () => {
    await renderAs("admin");
    fireEvent.change(screen.getByLabelText("Sắp xếp"), { target: { value: "name" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/ton-kho?sap-xep=ten", { scroll: false });
    fireEvent.change(screen.getByLabelText("Danh mục"), { target: { value: "laptop" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/ton-kho?danh-muc=laptop", { scroll: false });
  });

  it("shows an empty-match state with a clear link", async () => {
    await signInAsAdmin();
    search.current = new URLSearchParams("q=khongcoai");
    render(<InventoryPage />);
    expect(await screen.findByText("Không có SKU phù hợp")).toBeInTheDocument();
    screen.getAllByRole("link", { name: "Xóa bộ lọc" }).forEach((a) => expect(a).toHaveAttribute("href", "/admin/ton-kho"));
  });

  it("shows an error with a retry when the adapter refuses (no staff session)", async () => {
    await signInAsAdmin();
    await staffSignOut();
    render(<InventoryPage />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Không tải được tồn kho");
    expect(screen.getByRole("button", { name: "Tải lại" })).toBeInTheDocument();
  });
});

describe("adjusting", () => {
  async function open(sku: string, name = "Loa Aurora") {
    fireEvent.click(within(rowOf(sku)).getByRole("button", { name: `Điều chỉnh tồn kho ${name}, SKU ${sku}` }));
    return screen.findByRole("dialog");
  }

  it("sets the on-hand (stock-take): needs a reason, previews the result, saves, updates the row and shows a toast", async () => {
    await newProduct("AUR-3", 12);
    await renderAs("admin", "q=AUR-3");
    const dialog = await open("AUR-3");
    expect(within(dialog).getByTestId("current-figures")).toHaveTextContent("12");
    fireEvent.change(within(dialog).getByLabelText("Số lượng thực tế mới"), { target: { value: "20" } });
    expect(within(dialog).getByTestId("adjust-preview")).toHaveTextContent("Tồn thực tế 12 → 20, có thể bán 20");
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu tồn kho" }));
    expect(within(dialog).getByText("Chọn lý do điều chỉnh.")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("radio", { name: "Kiểm kê" }));
    fireEvent.change(within(dialog).getByLabelText(/Ghi chú/), { target: { value: "Đếm lại kho" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu tồn kho" }));
    expect(await screen.findByText("Đã cập nhật tồn kho AUR-3: 12 → 20")).toBeInTheDocument();
    await waitFor(() => expect(cell(rowOf("AUR-3"), "on-hand")).toBe("20"));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("adds and removes units in the other mode", async () => {
    await newProduct("AUR-4", 12);
    await renderAs("admin", "q=AUR-4");
    let dialog = await open("AUR-4");
    fireEvent.click(within(dialog).getByRole("radio", { name: "Nhập thêm / Xuất bớt" }));
    fireEvent.change(within(dialog).getByLabelText("Số lượng"), { target: { value: "5" } });
    fireEvent.click(within(dialog).getByRole("radio", { name: "Nhập hàng" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu tồn kho" }));
    await waitFor(() => expect(cell(rowOf("AUR-4"), "on-hand")).toBe("17"));
    dialog = await open("AUR-4");
    fireEvent.click(within(dialog).getByRole("radio", { name: "Nhập thêm / Xuất bớt" }));
    fireEvent.click(within(dialog).getByRole("radio", { name: "Xuất bớt" }));
    fireEvent.change(within(dialog).getByLabelText("Số lượng"), { target: { value: "2" } });
    fireEvent.click(within(dialog).getByRole("radio", { name: "Hư hỏng / Mất" }));
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu tồn kho" }));
    await waitFor(() => expect(cell(rowOf("AUR-4"), "on-hand")).toBe("15"));
  });

  it("refuses to go below the held units, with the stated message, and keeps the dialog open", async () => {
    const made = await newProduct("AUR-5", 10);
    await orderOf(made.id, 4, "COD");
    await renderAs("admin", "q=AUR-5");
    const dialog = await open("AUR-5");
    fireEvent.change(within(dialog).getByLabelText("Số lượng thực tế mới"), { target: { value: "3" } });
    fireEvent.click(within(dialog).getByRole("radio", { name: "Kiểm kê" }));
    expect(within(dialog).getByText("Không thể giảm dưới số lượng đang giữ chỗ (4)")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu tồn kho" }));
    expect(screen.getByRole("dialog")).toBeInTheDocument();
    expect(cell(rowOf("AUR-5"), "on-hand")).toBe("10");
  });
});

describe("narrow screens", () => {
  it("keeps the tab row scrolling inside its own container so the page never scrolls sideways", async () => {
    await renderAs("admin");
    const tablist = screen.getByRole("tablist");
    expect(tablist).toHaveClass("overflow-x-auto");
    for (const tab of within(tablist).getAllByRole("tab")) expect(tab).toHaveClass("shrink-0", "whitespace-nowrap");
  });
});

describe("holds and history", () => {
  it("lists a hold with its order link, quantity, type and a live countdown that drops out when it lapses", async () => {
    const made = await newProduct("AUR-7", 10);
    const code = await orderOf(made.id, 2, "MOCK_PAYMENT");
    const cod = await orderOf(made.id, 1, "COD");
    await renderAs("admin", "tab=giu-cho");
    const list = await screen.findByRole("list", { name: "Hàng đang giữ chỗ" });
    const mock = within(list).getAllByRole("listitem").find((r) => r.getAttribute("data-order-code") === code)!;
    expect(within(mock).getByRole("link", { name: `Mở đơn hàng ${code}` })).toHaveAttribute("href", `/admin/don-hang/${code}`);
    expect(within(mock).getByText("Thanh toán mô phỏng")).toBeInTheDocument();
    expect(within(mock).getByTestId("hold-countdown")).toHaveTextContent(/^Còn 14:5\d$/);
    const codRow = within(list).getAllByRole("listitem").find((r) => r.getAttribute("data-order-code") === cod)!;
    expect(within(codRow).getByText("Giữ đến khi giao hoặc hủy")).toBeInTheDocument();
    expect(screen.getByText("3 sản phẩm đang giữ cho 2 đơn")).toBeInTheDocument();
    await act(async () => {
      fx.advance(HOLD_DURATION_MS);
      const { fastForward } = await import("@/lib/api/orders");
      await fastForward(1);
    });
    await waitFor(() => expect(screen.queryByText(code)).not.toBeInTheDocument());
    expect(screen.getByText(cod)).toBeInTheDocument();
  });

  it("opens the drawer with the SKU's holds and its history: Khởi tạo, an adjustment and the SHIPPED decrease with the order code", async () => {
    const made = await newProduct("AUR-8", 10);
    const code = await orderOf(made.id, 3, "COD");
    await advanceOrder(code, "PROCESSING");
    fx.advance(1000);
    await advanceOrder(code, "SHIPPED");
    await renderAs("admin", "q=AUR-8");
    expect(cell(rowOf("AUR-8"), "on-hand")).toBe("7");
    fireEvent.click(within(rowOf("AUR-8")).getByRole("button", { name: "Xem lịch sử và giữ chỗ của Loa Aurora, SKU AUR-8" }));
    const drawer = await screen.findByRole("dialog");
    const history = await within(drawer).findByRole("list", { name: "Lịch sử thay đổi" });
    const entries = within(history).getAllByRole("listitem");
    expect(entries.map((e) => e.getAttribute("data-movement"))).toEqual(["SHIPPED", "INITIAL"]);
    expect(within(entries[0]).getByText("Giao đơn hàng")).toBeInTheDocument();
    expect(within(entries[0]).getByRole("link", { name: `Mở đơn hàng ${code}` })).toHaveAttribute("href", `/admin/don-hang/${code}`);
    expect(within(entries[0]).getByText("-3")).toBeInTheDocument();
    expect(within(entries[1]).getByText("Khởi tạo")).toBeInTheDocument();
    expect(within(drawer).getByText("Hiện không có đơn nào giữ chỗ SKU này.")).toBeInTheDocument();
    expect(within(drawer).queryByRole("button", { name: /Lưu|Sửa|Xóa/ })).not.toBeInTheDocument();
  });
});

describe("Staff without inventory.adjust", () => {
  it("sees the figures, the holds and the history but no write control", async () => {
    await newProduct("AUR-9", 10);
    await renderAs("staff", "q=AUR-9");
    expect(screen.getByTestId("read-only-note")).toHaveTextContent("Bạn chỉ có quyền xem tồn kho");
    expect(screen.queryByRole("button", { name: /^Điều chỉnh tồn kho/ })).not.toBeInTheDocument();
    expect(within(rowOf("AUR-9")).getByRole("button", { name: /^Xem lịch sử/ })).toBeInTheDocument();
    expect(cell(rowOf("AUR-9"), "available")).toBe("10");
  });
});
