import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getSession } from "@/lib/api";
import { peekStaff } from "@/lib/api/staff";
import { STAFF_SESSION_TTL_MS } from "@/lib/api/staffSession";
import { setup, signInAsAdmin, signInAsStaff, signInStaff, teardown, type Fixture } from "@/lib/api/testkit";
import { transact } from "@/lib/api/transaction";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { AdminFrame } from "./AdminFrame";
import { ADMIN_NAV } from "./adminNav";
import { resetLeavingAdmin } from "./adminSignOutFlow";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => pathnameRef.current }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

let fx: Fixture;
beforeEach(() => {
  resetLeavingAdmin();
  resetRouter("/admin");
});
afterEach(teardown);

const renderFrame = () =>
  render(
    <AdminFrame>
      <p>nội dung quản trị</p>
    </AdminFrame>,
  );

const FORBIDDEN_TITLE = "Bạn không có quyền truy cập chức năng này";

describe("AdminFrame guard", () => {
  it("sends a visitor without a staff session to the staff sign-in, carrying the path", async () => {
    fx = await setup({ signedIn: false });
    resetRouter("/admin/don-hang");
    renderFrame();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/dang-nhap?next=%2Fadmin%2Fdon-hang"));
    expect(screen.queryByText("nội dung quản trị")).not.toBeInTheDocument();
  });

  it("does not add a next for the dashboard itself", async () => {
    fx = await setup({ signedIn: false });
    renderFrame();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/dang-nhap"));
  });

  it("a customer session does not open the admin", async () => {
    fx = await setup(); // signed in as the demo customer
    resetRouter("/admin/san-pham");
    renderFrame();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/dang-nhap?next=%2Fadmin%2Fsan-pham"));
    expect(screen.queryByText("nội dung quản trị")).not.toBeInTheDocument();
  });

  it("shows the sign-in page bare, without the shell or a redirect", async () => {
    fx = await setup({ signedIn: false });
    resetRouter("/admin/dang-nhap");
    renderFrame();
    expect(await screen.findByText("nội dung quản trị")).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: "Menu quản trị" })).not.toBeInTheDocument();
    expect(router.replace).not.toHaveBeenCalled();
  });

  it("shows the 403 page inside the shell when the section needs a permission the staff member lacks", async () => {
    fx = await setup({ signedIn: false });
    await signInAsStaff();
    resetRouter("/admin/nhan-vien");
    renderFrame();
    expect(await screen.findByRole("heading", { level: 1, name: FORBIDDEN_TITLE })).toBeInTheDocument();
    expect(screen.queryByText("nội dung quản trị")).not.toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: "Menu quản trị" })).toBeInTheDocument();
    expect(router.replace).not.toHaveBeenCalled();
    expect(screen.getByRole("link", { name: "Về trang được phép" })).toHaveAttribute("href", "/admin");
  });

  it("applies the guard to a nested path of a section (order detail)", async () => {
    fx = await setup({ signedIn: false });
    await signInAsStaff();
    transact((db) => void (db.staff.find((s) => s.id === "s002")!.permissions = ["dashboard.view"]));
    resetRouter("/admin/don-hang/SS202612120001");
    renderFrame();
    expect(await screen.findByRole("heading", { name: FORBIDDEN_TITLE })).toBeInTheDocument();
  });

  it("lets the Admin open every section", async () => {
    fx = await setup({ signedIn: false });
    await signInAsAdmin();
    for (const item of ADMIN_NAV) {
      resetRouter(item.href);
      const { unmount } = renderFrame();
      expect(await screen.findByText("nội dung quản trị")).toBeInTheDocument();
      expect(screen.queryByRole("heading", { name: FORBIDDEN_TITLE })).not.toBeInTheDocument();
      unmount();
    }
  });
});

describe("AdminFrame shell", () => {
  it("shows the Admin the whole menu, the name, the role and the top-bar actions", async () => {
    fx = await setup({ signedIn: false });
    await signInAsAdmin();
    renderFrame();
    expect(await screen.findByText("nội dung quản trị")).toBeInTheDocument();
    const nav = screen.getByRole("navigation", { name: "Menu quản trị" });
    expect([...nav.querySelectorAll("a")].map((a) => a.textContent)).toEqual(["Tổng quan", "Sản phẩm", "Danh mục", "Tồn kho", "Đơn hàng", "Xử lý giao hàng", "Nhân viên & phân quyền"]);
    expect(screen.getByRole("link", { name: "Tổng quan" })).toHaveAttribute("aria-current", "page");
    expect(screen.getByText("Lê Hoàng Nam")).toBeInTheDocument();
    expect(screen.getByText("Quản trị viên")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Xem cửa hàng" })).toHaveAttribute("href", "/");
    expect(screen.getByRole("button", { name: "Đăng xuất" })).toBeInTheDocument();
  });

  it("hides the entries a Staff account may not open, and shows its role", async () => {
    fx = await setup({ signedIn: false });
    await signInAsStaff();
    renderFrame();
    expect(await screen.findByText("nội dung quản trị")).toBeInTheDocument();
    const nav = screen.getByRole("navigation", { name: "Menu quản trị" });
    expect([...nav.querySelectorAll("a")].map((a) => a.textContent)).toEqual(["Tổng quan", "Sản phẩm", "Danh mục", "Tồn kho", "Đơn hàng", "Xử lý giao hàng"]);
    expect(screen.queryByRole("link", { name: "Nhân viên & phân quyền" })).not.toBeInTheDocument();
    expect(screen.getByText("Nhân viên", { selector: "span" })).toBeInTheDocument();
  });

  it("never shows raw role or permission codes", async () => {
    fx = await setup({ signedIn: false });
    await signInAsAdmin();
    const { container } = renderFrame();
    await screen.findByText("nội dung quản trị");
    expect(container.textContent).not.toMatch(/\bADMIN\b|\bSTAFF\b|\.view|\.manage|\.adjust/);
  });

  it("signs out of the staff session only, and goes to the staff sign-in", async () => {
    fx = await setup();
    await signInAsAdmin();
    renderFrame();
    fireEvent.click(await screen.findByRole("button", { name: "Đăng xuất" }));
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/dang-nhap"));
    expect(peekStaff()).toBeNull();
    expect(await getSession()).not.toBeNull();
    expect(router.replace).not.toHaveBeenCalledWith(expect.stringContaining("next="));
  });
});

describe("AdminFrame session re-validation", () => {
  it("sends a staff member whose account was deactivated to the sign-in with the reason, and drops the session", async () => {
    fx = await setup({ signedIn: false });
    await signInAsStaff();
    renderFrame();
    expect(await screen.findByText("nội dung quản trị")).toBeInTheDocument();
    act(() => transact((db) => void (db.staff.find((s) => s.id === "s002")!.active = false)));
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/dang-nhap?ly-do=vo-hieu"));
    await waitFor(() => expect(screen.queryByText("nội dung quản trị")).not.toBeInTheDocument());
    expect(peekStaff()).toBeNull();
    // Dropping the dead session must not trigger a second redirect that would lose the reason.
    expect(router.replace).toHaveBeenCalledTimes(1);
  });

  it("re-checks on each navigation: a permission removed meanwhile turns the next page into the 403 page", async () => {
    fx = await setup({ signedIn: false });
    await signInAsStaff();
    const view = renderFrame();
    expect(await screen.findByText("nội dung quản trị")).toBeInTheDocument();
    act(() => transact((db) => void (db.staff.find((s) => s.id === "s002")!.permissions = ["dashboard.view"])));
    pathnameRef.current = "/admin/ton-kho";
    view.rerender(
      <AdminFrame>
        <p>nội dung quản trị</p>
      </AdminFrame>,
    );
    expect(await screen.findByRole("heading", { name: FORBIDDEN_TITLE })).toBeInTheDocument();
    const nav = screen.getByRole("navigation", { name: "Menu quản trị" });
    expect([...nav.querySelectorAll("a")].map((a) => a.textContent)).toEqual(["Tổng quan"]);
  });

  it("ends the session at the eight-hour expiry", async () => {
    fx = await setup({ signedIn: false });
    await signInAsStaff();
    renderFrame();
    expect(await screen.findByText("nội dung quản trị")).toBeInTheDocument();
    fx.at(STAFF_SESSION_TTL_MS + 1);
    act(() => void window.dispatchEvent(new Event("focus")));
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/dang-nhap?ly-do=het-han"));
  });

  it("a deactivated account never gets in through the shell", async () => {
    fx = await setup({ signedIn: false });
    await expect(signInStaff("thilan@shopsphere.vn", "nhanvien123")).rejects.toMatchObject({ code: "ACCOUNT_DISABLED" });
    renderFrame();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/dang-nhap"));
  });
});
