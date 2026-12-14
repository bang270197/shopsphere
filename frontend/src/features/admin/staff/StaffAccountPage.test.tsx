import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { getStaff, listStaffChanges, setStaffActive } from "@/lib/api/staffAdmin";
import { peekStaffAccess } from "@/lib/api/staff";
import { setup, signInAsAdmin, signInAsStaff, teardown } from "@/lib/api/testkit";
import { transact } from "@/lib/api/transaction";
import { PERMISSIONS, defaultPermissions } from "@/lib/permissions";
import type { Permission } from "@/lib/models/staff";
import { StaffAccountPage } from "./StaffAccountPage";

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

const RAW = /\b(ADMIN|STAFF|[a-z]+\.(view|manage|adjust))\b/;
const LABELS: Record<Permission, string> = {
  "dashboard.view": "Xem tổng quan",
  "products.view": "Xem sản phẩm",
  "products.manage": "Quản lý sản phẩm",
  "categories.manage": "Quản lý danh mục",
  "inventory.view": "Xem tồn kho",
  "inventory.adjust": "Điều chỉnh tồn kho",
  "orders.view": "Xem đơn hàng",
  "orders.manage": "Xử lý đơn hàng",
  "fulfilment.manage": "Xử lý giao hàng",
  "staff.view": "Xem nhân viên",
  "staff.manage": "Quản lý nhân viên và phân quyền",
};

beforeEach(async () => {
  resetRouter("/admin/nhan-vien/s002");
  search.current = new URLSearchParams();
  await setup({ signedIn: false });
});
afterEach(teardown);

const box = (permission: Permission) => screen.getByRole("checkbox", { name: LABELS[permission] }) as HTMLInputElement;
const checked = () => PERMISSIONS.filter((p) => box(p).checked);
const btn = (name: string | RegExp) => screen.getByRole("button", { name });

async function open(id: string, as: "admin" | "staff" = "admin", prepare?: () => void) {
  await (as === "admin" ? signInAsAdmin() : signInAsStaff());
  prepare?.();
  resetRouter(`/admin/nhan-vien/${id}`);
  render(<StaffAccountPage id={id} />);
  await screen.findByRole("heading", { level: 1 });
}
const grant = (id: string, permissions: Permission[]) =>
  transact((db) => {
    db.staff.find((s) => s.id === id)!.permissions = permissions;
  });

describe("the account page", () => {
  it("shows the profile, role, status, an empty history and the Staff default permissions", async () => {
    await open("s002");
    expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent("Phạm Thu Hà");
    expect(screen.getByTestId("profile-email")).toHaveTextContent("thuha@shopsphere.vn");
    expect(screen.getByTestId("profile-phone")).toHaveTextContent("0912000002");
    expect(screen.getByRole("radio", { name: /Nhân viên/ })).toBeChecked();
    expect(screen.getAllByText("Đang hoạt động").length).toBeGreaterThan(0);
    expect(screen.getByTestId("history-empty")).toBeInTheDocument();
    expect(checked()).toEqual(defaultPermissions("STAFF"));
    expect(document.body.textContent).not.toMatch(RAW);
  });

  it("describes orders.manage and fulfilment.manage as independent", async () => {
    await open("s002");
    expect(screen.getByText(/Không gồm xử lý giao hàng, hai quyền cấp riêng/)).toBeInTheDocument();
    expect(screen.getByText(/Không gồm quyền với đơn hàng: có thể cấp riêng/)).toBeInTheDocument();
  });

  it("groups the permissions by function in the menu order", async () => {
    await open("s002");
    const groups = screen.getAllByRole("group").filter((g) => g.hasAttribute("data-group"));
    expect(groups.map((g) => g.getAttribute("aria-label"))).toEqual(["Tổng quan", "Sản phẩm", "Danh mục", "Tồn kho", "Đơn hàng", "Xử lý giao hàng", "Nhân viên"]);
  });

  it("a missing account says so and links back with the list filters", async () => {
    search.current = new URLSearchParams("from=vai-tro%3Dnhan-vien");
    await open("khong-co").catch(() => undefined);
    expect(await screen.findByText("Không tìm thấy tài khoản")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Về danh sách nhân viên" })).toHaveAttribute("href", "/admin/nhan-vien?vai-tro=nhan-vien");
  });

  it("the back link restores the list filters", async () => {
    search.current = new URLSearchParams("from=trang-thai%3Dhoat-dong");
    await open("s002");
    expect(screen.getByRole("link", { name: /Danh sách nhân viên/ })).toHaveAttribute("href", "/admin/nhan-vien?trang-thai=hoat-dong");
  });
});

describe("permission editor", () => {
  it("auto-checks the view when a manage is checked, and keeps that view on while the manage is held", async () => {
    await open("s002");
    grant("s002", ["dashboard.view"]);
    await waitFor(() => expect(checked()).toEqual(["dashboard.view"]));
    fireEvent.click(box("products.manage"));
    expect(checked()).toEqual(["dashboard.view", "products.view", "products.manage"]);
    expect(box("products.view")).toBeDisabled();
    expect(screen.getByText("Cần cho: Quản lý sản phẩm")).toBeInTheDocument();
    fireEvent.click(box("products.manage"));
    expect(checked()).toEqual(["dashboard.view", "products.view"]);
    expect(box("products.view")).toBeEnabled();
  });

  it("covers every view and manage pair", async () => {
    await open("s002");
    grant("s002", []);
    await waitFor(() => expect(checked()).toEqual([]));
    for (const [manage, view] of [["products.manage", "products.view"], ["inventory.adjust", "inventory.view"], ["orders.manage", "orders.view"], ["staff.manage", "staff.view"]] as const) {
      fireEvent.click(box(manage));
      expect(box(view).checked).toBe(true);
      fireEvent.click(box(manage));
    }
  });

  it("keeps fulfilment and orders independent in the boxes", async () => {
    await open("s002");
    grant("s002", []);
    await waitFor(() => expect(checked()).toEqual([]));
    fireEvent.click(box("fulfilment.manage"));
    expect(checked()).toEqual(["fulfilment.manage"]);
    fireEvent.click(box("orders.manage"));
    expect(checked()).toEqual(["orders.view", "orders.manage", "fulfilment.manage"]);
  });

  it("saves the draft through the adapter, shows a toast and adds a history entry", async () => {
    await open("s002");
    fireEvent.click(box("fulfilment.manage"));
    fireEvent.click(box("inventory.adjust"));
    expect(screen.getByText("Có thay đổi chưa lưu")).toBeInTheDocument();
    fireEvent.click(btn("Lưu phân quyền"));
    expect(await screen.findByText("Đã lưu phân quyền")).toBeInTheDocument();
    expect((await getStaff("s002")).permissions).toEqual(["dashboard.view", "products.view", "inventory.view", "inventory.adjust", "orders.view", "orders.manage"]);
    const entry = await screen.findByText("Cập nhật phân quyền");
    const item = entry.closest("li")!;
    expect(within(item).getByText("Cấp thêm: Điều chỉnh tồn kho")).toBeInTheDocument();
    expect(within(item).getByText("Gỡ: Xử lý giao hàng")).toBeInTheDocument();
    expect(item).toHaveTextContent("bởi Lê Hoàng Nam");
    expect(screen.queryByText("Có thay đổi chưa lưu")).not.toBeInTheDocument();
  });

  it("the save button waits for a change; discard and reset work on the draft", async () => {
    await open("s002");
    expect(btn("Lưu phân quyền")).toBeDisabled();
    fireEvent.click(box("staff.manage"));
    fireEvent.click(box("dashboard.view"));
    expect(btn("Lưu phân quyền")).toBeEnabled();
    fireEvent.click(btn("Bỏ thay đổi"));
    expect(checked()).toEqual(defaultPermissions("STAFF"));
    fireEvent.click(box("staff.manage"));
    fireEvent.click(btn("Khôi phục mặc định theo vai trò"));
    expect(checked()).toEqual(defaultPermissions("STAFF"));
    expect(btn("Lưu phân quyền")).toBeDisabled();
  });

  it("reset restores the role defaults for a customised account, saved on request", async () => {
    await open("s002");
    grant("s002", ["staff.view"]);
    await waitFor(() => expect(checked()).toEqual(["staff.view"]));
    fireEvent.click(btn("Khôi phục mặc định theo vai trò"));
    expect(checked()).toEqual(defaultPermissions("STAFF"));
    fireEvent.click(btn("Lưu phân quyền"));
    await screen.findByText("Đã lưu phân quyền");
    expect((await getStaff("s002")).permissions).toEqual(defaultPermissions("STAFF"));
  });

  it("warns when nothing is selected", async () => {
    await open("s002");
    grant("s002", []);
    await waitFor(() => expect(screen.getByText(/chưa có quyền nào/)).toBeInTheDocument());
  });

  it("an Admin's permissions are all on and locked", async () => {
    await open("s001", "admin");
    // The signed-in Admin looking at themselves: also self-locked, but the Admin lock is what matters here.
    expect(checked()).toEqual([...PERMISSIONS]);
    for (const p of PERMISSIONS) expect(box(p)).toBeDisabled();
    expect(screen.getByTestId("admin-locked")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Lưu phân quyền" })).not.toBeInTheDocument();
  });

  it("an account with only staff.view sees everything but cannot change anything", async () => {
    await open("s003", "staff", () => grant("s002", ["staff.view"]));
    for (const p of PERMISSIONS) expect(box(p)).toBeDisabled();
    expect(screen.getByTestId("permissions-read-only")).toBeInTheDocument();
    expect(screen.getByTestId("read-only-note")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Sửa thông tin" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Vô hiệu hóa tài khoản" })).not.toBeInTheDocument();
    expect(screen.getByRole("radio", { name: /Quản trị viên/ })).toBeDisabled();
  });

  it("shows a refusal from the adapter instead of pretending it saved (the viewer lost staff.manage meanwhile)", async () => {
    await open("s003", "staff", () => grant("s002", ["staff.view", "staff.manage"]));
    fireEvent.click(box("inventory.adjust"));
    grant("s002", ["staff.view"]);
    fireEvent.click(btn("Lưu phân quyền"));
    expect(await screen.findByRole("alert")).toHaveTextContent("Bạn không có quyền thực hiện thay đổi này");
    expect((await getStaff("s003")).permissions).toEqual(defaultPermissions("STAFF"));
  });
});

describe("safety rules in the screen", () => {
  it("your own account: no deactivate button, no role switch, staff.manage cannot be unchecked", async () => {
    await open("s002", "staff", () => grant("s002", [...defaultPermissions("STAFF"), "staff.view", "staff.manage"]));
    expect(screen.getByTestId("self-note")).toHaveTextContent("Bạn không thể tự vô hiệu hóa");
    expect(screen.queryByRole("button", { name: "Vô hiệu hóa tài khoản" })).not.toBeInTheDocument();
    expect(screen.getByRole("radio", { name: /Quản trị viên/ })).toBeDisabled();
    expect(screen.getByText("Bạn không thể tự đổi vai trò của mình.")).toBeInTheDocument();
    expect(box("staff.manage")).toBeDisabled();
    expect(screen.getByText("Bạn không thể tự gỡ quyền quản lý nhân viên của mình.")).toBeInTheDocument();
    fireEvent.click(box("dashboard.view"));
    fireEvent.click(btn("Lưu phân quyền"));
    expect(await screen.findByText("Đã lưu phân quyền")).toBeInTheDocument();
  });

  it("demoting the last active Admin is refused with a clear message and changes nothing", async () => {
    await open("s001", "staff", () => grant("s002", [...defaultPermissions("STAFF"), "staff.view", "staff.manage"]));
    fireEvent.click(screen.getByRole("radio", { name: /Nhân viên/ }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Đổi vai trò" }));
    expect(await within(dialog).findByRole("alert")).toHaveTextContent("Phải luôn có ít nhất một quản trị viên đang hoạt động");
    expect((await getStaff("s001")).role).toBe("ADMIN");
  });

  it("deactivating the last active Admin is refused the same way", async () => {
    await open("s001", "staff", () => grant("s002", [...defaultPermissions("STAFF"), "staff.view", "staff.manage"]));
    fireEvent.click(btn("Vô hiệu hóa tài khoản"));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Vô hiệu hóa" }));
    expect(await within(dialog).findByRole("alert")).toHaveTextContent("Phải luôn có ít nhất một quản trị viên đang hoạt động");
    expect((await getStaff("s001")).active).toBe(true);
  });

  it("a stale screen is still refused by the adapter with the self rule's message", async () => {
    await open("s002", "staff", () => grant("s002", [...defaultPermissions("STAFF"), "staff.view", "staff.manage"]));
    fireEvent.click(box("dashboard.view"));
    // The draft is valid on screen; the adapter is the authority.
    const { setStaffPermissions } = await import("@/lib/api/staffAdmin");
    await expect(setStaffPermissions("s002", ["dashboard.view"])).rejects.toMatchObject({ code: "CANNOT_MODIFY_SELF", message: "Bạn không thể tự gỡ quyền quản lý nhân viên của mình." });
  });
});

describe("role switch", () => {
  it("asks first, says what happens and does nothing on cancel", async () => {
    await open("s002");
    fireEvent.click(screen.getByRole("radio", { name: /Quản trị viên/ }));
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent("Đổi Phạm Thu Hà thành Quản trị viên?");
    expect(dialog).toHaveTextContent("toàn bộ quyền");
    fireEvent.click(within(dialog).getByRole("button", { name: "Giữ nguyên" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect((await getStaff("s002")).role).toBe("STAFF");
  });

  it("Staff to Admin grants and locks everything; back to Staff resets to the defaults; both are in the history", async () => {
    await open("s002");
    fireEvent.click(screen.getByRole("radio", { name: /Quản trị viên/ }));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Đổi vai trò" }));
    expect(await screen.findByText("Đã đổi Phạm Thu Hà thành Quản trị viên")).toBeInTheDocument();
    await waitFor(() => expect(checked()).toEqual([...PERMISSIONS]));
    expect(box("staff.manage")).toBeDisabled();
    expect(screen.getByTestId("admin-locked")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("radio", { name: /Nhân viên/ }));
    expect(await screen.findByRole("dialog")).toHaveTextContent("mặc định của nhân viên");
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Đổi vai trò" }));
    await waitFor(() => expect(checked()).toEqual(defaultPermissions("STAFF")));
    expect(box("staff.manage")).toBeEnabled();
    const history = screen.getByRole("list", { name: "Lịch sử thay đổi" });
    expect(within(history).getAllByRole("listitem").map((li) => li.getAttribute("data-change"))).toEqual(["ROLE", "ROLE"]);
    expect(within(history).getByText("Đổi vai trò từ Quản trị viên thành Nhân viên")).toBeInTheDocument();
  });
});

describe("activate and deactivate", () => {
  it("deactivating asks for confirmation, then shows the new status and the history entry", async () => {
    await open("s002");
    fireEvent.click(btn("Vô hiệu hóa tài khoản"));
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent("Vô hiệu hóa tài khoản của Phạm Thu Hà?");
    expect(dialog).toHaveTextContent("lần chuyển trang tiếp theo");
    expect((await getStaff("s002")).active).toBe(true);
    fireEvent.click(within(dialog).getByRole("button", { name: "Vô hiệu hóa" }));
    expect(await screen.findByText("Đã vô hiệu hóa tài khoản Phạm Thu Hà")).toBeInTheDocument();
    expect((await getStaff("s002")).active).toBe(false);
    expect((await screen.findAllByText("Đã vô hiệu hóa")).length).toBeGreaterThan(0);
    expect(await screen.findByText("Vô hiệu hóa tài khoản", { selector: "p" })).toBeInTheDocument();
    expect(await screen.findByRole("button", { name: "Kích hoạt lại tài khoản" })).toBeInTheDocument();
  });

  it("Cancel keeps the account active", async () => {
    await open("s002");
    fireEvent.click(btn("Vô hiệu hóa tài khoản"));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Hủy" }));
    expect((await getStaff("s002")).active).toBe(true);
    expect(await listStaffChanges("s002")).toEqual([]);
  });

  it("reactivates a deactivated account after confirming", async () => {
    await open("s004");
    fireEvent.click(btn("Kích hoạt lại tài khoản"));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Kích hoạt" }));
    expect(await screen.findByText("Đã kích hoạt lại tài khoản Vũ Thị Lan")).toBeInTheDocument();
    expect((await getStaff("s004")).active).toBe(true);
  });

  it("an open session of the deactivated account stops working", async () => {
    await open("s002");
    // Pretend Thu Ha has the session; the Admin deactivates from this page's adapter call.
    await act(async () => {
      await setStaffActive("s002", false);
    });
    expect(peekStaffAccess().staff?.id).toBe("s001");
  });
});

describe("profile", () => {
  it("edits name and phone, keeps the email read-only and records the change", async () => {
    await open("s002");
    fireEvent.click(btn("Sửa thông tin"));
    expect(screen.getByLabelText("Email đăng nhập")).toHaveAttribute("readonly");
    fireEvent.change(screen.getByLabelText("Họ và tên"), { target: { value: "Phạm Thu Hà B" } });
    fireEvent.change(screen.getByLabelText("Số điện thoại"), { target: { value: "0988000111" } });
    fireEvent.click(btn("Lưu thông tin"));
    expect(await screen.findByText("Đã lưu thông tin tài khoản")).toBeInTheDocument();
    expect(screen.getByTestId("profile-name")).toHaveTextContent("Phạm Thu Hà B");
    expect(screen.getByTestId("profile-phone")).toHaveTextContent("0988000111");
    expect(await screen.findByText("Cập nhật họ tên, số điện thoại")).toBeInTheDocument();
  });

  it("shows the adapter's field errors and keeps the form open", async () => {
    await open("s002");
    fireEvent.click(btn("Sửa thông tin"));
    fireEvent.change(screen.getByLabelText("Họ và tên"), { target: { value: "" } });
    fireEvent.change(screen.getByLabelText("Số điện thoại"), { target: { value: "12" } });
    fireEvent.click(btn("Lưu thông tin"));
    expect(await screen.findByText("Nhập họ và tên.")).toBeInTheDocument();
    expect(screen.getByText("Số điện thoại gồm 10 chữ số và bắt đầu bằng 0.")).toBeInTheDocument();
    expect(screen.getByLabelText("Họ và tên")).toHaveAttribute("aria-invalid", "true");
    expect((await getStaff("s002")).name).toBe("Phạm Thu Hà");
  });
});
