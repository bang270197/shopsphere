import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { listCategories } from "@/lib/api/catalog";
import { listCategoriesAdmin, setCategoryVisibility } from "@/lib/api/catalogAdmin";
import { CATALOG_STORAGE_KEY } from "@/lib/api/catalogStore";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "@/lib/api/testkit";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { CategoryManagerPage } from "./CategoryManagerPage";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => pathnameRef.current }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

let fx: Fixture;
beforeEach(async () => {
  resetRouter("/admin/danh-muc");
  fx = await setup({ signedIn: false });
});
afterEach(teardown);

const row = (name: string) => screen.getAllByRole("rowheader").find((th) => th.querySelector("p")?.textContent === name)!.closest("tr")!;
const names = () => screen.getAllByRole("rowheader").map((th) => th.querySelector("p")!.textContent);

async function renderAs(role: "admin" | "staff") {
  await (role === "admin" ? signInAsAdmin() : signInAsStaff());
  render(<CategoryManagerPage />);
  await screen.findByRole("table");
}

describe("category tree", () => {
  it("shows both levels with name, storefront path, product count, visibility and order", async () => {
    await renderAs("admin");
    const subs = (await listCategoriesAdmin()).reduce((sum, c) => sum + c.children.length, 0);
    expect(screen.getByText(`8 danh mục, ${subs} danh mục con`)).toBeInTheDocument();
    const laptop = row("Laptop");
    expect(within(laptop).getByText("/danh-muc/laptop")).toBeInTheDocument();
    expect(within(laptop).getByText("Đang hiển thị")).toBeInTheDocument();
    expect(within(laptop).getByText("5")).toBeInTheDocument();
    const gaming = row("Laptop gaming");
    expect(within(gaming).getByText("/danh-muc/laptop?nhom=laptop-gaming")).toBeInTheDocument();
    expect(names().slice(0, 2)).toEqual(["Điện thoại & máy tính bảng", "Điện thoại thông minh"]);
    expect(screen.queryByText(/OUT_OF_STOCK|CATEGORY_NOT_EMPTY|SLUG_TAKEN/)).not.toBeInTheDocument();
  });

  it("collapses and expands the subcategories of one category and of all", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "Thu gọn danh mục con của Laptop" }));
    expect(screen.queryByRole("rowheader", { name: /Laptop gaming/ })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Thu gọn tất cả" }));
    expect(screen.getAllByRole("rowheader")).toHaveLength(8);
    fireEvent.click(screen.getByRole("button", { name: "Mở rộng tất cả" }));
    expect(screen.getByRole("rowheader", { name: /Laptop gaming/ })).toBeInTheDocument();
  });
});

describe("Admin", () => {
  it("adds a category: the slug follows the name, the new row appears and the storefront lists it", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm danh mục" }));
    const dialog = await screen.findByRole("dialog", { name: "Thêm danh mục" });
    fireEvent.change(within(dialog).getByLabelText("Tên danh mục"), { target: { value: "Thể thao & dã ngoại" } });
    expect(within(dialog).getByLabelText("Đường dẫn")).toHaveValue("the-thao-da-ngoai");
    expect(within(dialog).getByText("Địa chỉ trên cửa hàng: /danh-muc/the-thao-da-ngoai")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByLabelText("Xanh lá"));
    fireEvent.click(within(dialog).getByRole("button", { name: "Thêm danh mục" }));
    expect(await screen.findByRole("rowheader", { name: /Thể thao & dã ngoại/ })).toBeInTheDocument();
    expect(screen.getByText("Đã thêm danh mục “Thể thao & dã ngoại”")).toBeInTheDocument();
    expect((await listCategories()).at(-1)).toMatchObject({ slug: "the-thao-da-ngoai", tone: "green" });
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("shows field messages for an empty name and for a taken slug, without closing the dialog", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm danh mục" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Thêm danh mục" }));
    expect(await within(dialog).findByText("Nhập tên danh mục.")).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText("Tên danh mục"), { target: { value: "Máy tính xách tay" } });
    fireEvent.change(within(dialog).getByLabelText("Đường dẫn"), { target: { value: "laptop" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Thêm danh mục" }));
    expect(await within(dialog).findByText(/đã được dùng cho một danh mục khác/)).toBeInTheDocument();
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });

  it("edits a category and warns that a changed slug breaks the old link", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "Sửa danh mục Laptop" }));
    const dialog = await screen.findByRole("dialog", { name: "Sửa danh mục Laptop" });
    expect(within(dialog).queryByText(/không còn mở được/)).not.toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText("Đường dẫn"), { target: { value: "may-tinh" } });
    expect(within(dialog).getByText(/liên kết cũ \/danh-muc\/laptop không còn mở được/)).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu danh mục" }));
    expect(await screen.findByText("/danh-muc/may-tinh")).toBeInTheDocument();
    expect((await listCategories()).map((c) => c.slug)).toContain("may-tinh");
  });

  it("adds a subcategory to a category", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "Thêm danh mục con cho Laptop" }));
    const dialog = await screen.findByRole("dialog", { name: "Thêm danh mục con của Laptop" });
    expect(within(dialog).queryByText("Màu nền")).not.toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText("Tên danh mục"), { target: { value: "Màn hình" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Thêm danh mục" }));
    expect(await screen.findByRole("rowheader", { name: /Màn hình/ })).toBeInTheDocument();
  });

  it("moves a category down with the button, announces it and keeps focus on the control", async () => {
    await renderAs("admin");
    expect(screen.getByRole("button", { name: "Chuyển Điện thoại & máy tính bảng lên trên" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Chuyển Điện thoại & máy tính bảng xuống dưới" }));
    await waitFor(() => expect(names().filter((n) => ["Điện thoại & máy tính bảng", "Laptop"].includes(n!))).toEqual(["Laptop", "Điện thoại & máy tính bảng"]));
    expect(screen.getByText("Đã chuyển Điện thoại & máy tính bảng lên vị trí 2 trong 8.")).toBeInTheDocument();
    await waitFor(() => expect(document.activeElement).toBe(screen.getByRole("button", { name: "Chuyển Điện thoại & máy tính bảng xuống dưới" })));
    expect((await listCategories())[1].slug).toBe("dien-thoai-may-tinh-bang");
  });

  it("hides a category (badge, undo) and the storefront drops it", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "Ẩn danh mục Laptop khỏi cửa hàng" }));
    await waitFor(() => expect(within(row("Laptop")).getByText("Đang ẩn")).toBeInTheDocument());
    expect((await listCategories()).map((c) => c.slug)).not.toContain("laptop");
    expect(within(row("Laptop gaming")).getByText("Ẩn theo mục cha")).toBeInTheDocument();
    expect(screen.getByText(/, 1 đang ẩn$/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Hoàn tác" }));
    await waitFor(() => expect(within(row("Laptop")).getByText("Đang hiển thị")).toBeInTheDocument());
    expect((await listCategories()).map((c) => c.slug)).toContain("laptop");
  });

  it("explains why a category with products cannot be deleted and offers to hide it", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "Xóa danh mục Laptop" }));
    const dialog = await screen.findByRole("dialog", { name: "Chưa thể xóa Laptop" });
    expect(within(dialog).getByText("3 danh mục con")).toBeInTheDocument();
    expect(within(dialog).getByText("5 sản phẩm")).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Ẩn khỏi cửa hàng" }));
    await waitFor(() => expect(within(row("Laptop")).getByText("Đang ẩn")).toBeInTheDocument());
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect((await listCategoriesAdmin()).find((c) => c.slug === "laptop")).toBeDefined();
  });

  it("deletes an empty category after confirming", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm danh mục" }));
    const form = await screen.findByRole("dialog");
    fireEvent.change(within(form).getByLabelText("Tên danh mục"), { target: { value: "Tạm thời" } });
    fireEvent.click(within(form).getByRole("button", { name: "Thêm danh mục" }));
    await screen.findByRole("rowheader", { name: /Tạm thời/ });
    fireEvent.click(screen.getByRole("button", { name: "Xóa danh mục Tạm thời" }));
    const dialog = await screen.findByRole("dialog", { name: "Xóa danh mục Tạm thời?" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Xóa danh mục" }));
    await waitFor(() => expect(screen.queryByRole("rowheader", { name: /Tạm thời/ })).not.toBeInTheDocument());
    expect(screen.getByText("Đã xóa danh mục “Tạm thời”")).toBeInTheDocument();
  });

  it("falls back to the explanation when the adapter says the category is not empty after all", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "+ Thêm danh mục" }));
    const form = await screen.findByRole("dialog");
    fireEvent.change(within(form).getByLabelText("Tên danh mục"), { target: { value: "Vừa trống" } });
    fireEvent.click(within(form).getByRole("button", { name: "Thêm danh mục" }));
    await screen.findByRole("rowheader", { name: /Vừa trống/ });
    fireEvent.click(screen.getByRole("button", { name: "Xóa danh mục Vừa trống" }));
    const dialog = await screen.findByRole("dialog", { name: "Xóa danh mục Vừa trống?" });
    // another tab adds a subcategory before this one confirms
    const { createCategory } = await import("@/lib/api/catalogAdmin");
    const parent = (await listCategoriesAdmin()).find((c) => c.name === "Vừa trống")!;
    await act(async () => void (await createCategory({ name: "Con mới" }, parent.id)));
    fireEvent.click(within(dialog).getByRole("button", { name: "Xóa danh mục" }));
    expect(await screen.findByRole("dialog", { name: "Chưa thể xóa Vừa trống" })).toBeInTheDocument();
  });

  it("restores the sample data from the mock-only area after confirming", async () => {
    await renderAs("admin");
    fireEvent.click(screen.getByRole("button", { name: "Ẩn danh mục Laptop khỏi cửa hàng" }));
    await waitFor(() => expect(fx.storage.getItem(CATALOG_STORAGE_KEY)).not.toBeNull());
    const area = screen.getByRole("region", { name: "Dữ liệu mẫu" });
    expect(within(area).getByText("Chỉ có trong bản thử nghiệm")).toBeInTheDocument();
    fireEvent.click(within(area).getByRole("button", { name: "Khôi phục dữ liệu mẫu" }));
    const dialog = await screen.findByRole("dialog", { name: "Khôi phục dữ liệu mẫu?" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Khôi phục" }));
    await waitFor(() => expect(within(row("Laptop")).getByText("Đang hiển thị")).toBeInTheDocument());
    expect(fx.storage.getItem(CATALOG_STORAGE_KEY)).toBeNull();
    expect(screen.getByText("Đã khôi phục dữ liệu mẫu")).toBeInTheDocument();
  });

  it("follows a change made elsewhere (another tab) without a reload", async () => {
    await renderAs("admin");
    await act(async () => void (await setCategoryVisibility("laptop", true)));
    await waitFor(() => expect(within(row("Laptop")).getByText("Đang ẩn")).toBeInTheDocument());
  });
});

describe("Staff without categories.manage", () => {
  it("sees the tree but no write control, and a note saying why", async () => {
    await renderAs("staff");
    expect(screen.getByText(/Bạn chỉ có quyền xem danh mục/)).toBeInTheDocument();
    expect(screen.getByRole("rowheader", { name: /Laptop gaming/ })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Thêm danh mục/ })).not.toBeInTheDocument();
    for (const name of [/^Sửa danh mục/, /^Xóa danh mục/, /^Ẩn danh mục/, /^Chuyển /, /Khôi phục dữ liệu mẫu/, /^Thêm danh mục con/]) {
      expect(screen.queryAllByRole("button", { name })).toHaveLength(0);
    }
    expect(screen.queryByRole("region", { name: "Dữ liệu mẫu" })).not.toBeInTheDocument();
    expect(screen.getAllByRole("rowheader").length).toBeGreaterThan(8);
  });
});
