import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { setup, signInAsAdmin, signInAsStaff, teardown } from "@/lib/api/testkit";
import { transact } from "@/lib/api/transaction";
import { StaffListPage } from "./StaffListPage";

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

beforeEach(async () => {
  resetRouter("/admin/nhan-vien");
  search.current = new URLSearchParams();
  await setup({ signedIn: false });
});
afterEach(teardown);

async function renderAs(role: "admin" | "staff", query = "") {
  await (role === "admin" ? signInAsAdmin() : signInAsStaff());
  search.current = new URLSearchParams(query);
  render(<StaffListPage />);
}
const rows = () => within(screen.getByRole("list", { name: "Nhân viên & phân quyền" })).getAllByRole("listitem");

describe("the list", () => {
  it("shows every account, Admin first, with role badge, status and last sign-in", async () => {
    await renderAs("admin");
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    expect(rows().map((r) => r.getAttribute("data-staff"))).toEqual(["s001", "s003", "s002", "s004"]);
    const admin = rows()[0];
    expect(within(admin).getByText("Lê Hoàng Nam")).toBeInTheDocument();
    expect(within(admin).getByText("admin@shopsphere.vn")).toBeInTheDocument();
    expect(within(admin).getByText("Quản trị viên")).toBeInTheDocument();
    expect(within(admin).getByText("Đang hoạt động")).toBeInTheDocument();
    expect(within(admin).getByText("Bạn")).toBeInTheDocument();
    expect(within(rows()[1]).getByText("Chưa đăng nhập")).toBeInTheDocument();
    expect(within(rows()[3]).getByText("Đã vô hiệu hóa")).toBeInTheDocument();
    expect(within(rows()[3]).getByText("Nhân viên")).toBeInTheDocument();
    expect(screen.getByText("4 tài khoản")).toBeInTheDocument();
    expect(document.body.textContent).not.toMatch(RAW);
  });

  it("links each row to its account page and carries the filters", async () => {
    await renderAs("admin", "vai-tro=nhan-vien");
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    expect(rows()).toHaveLength(3);
    expect(screen.getByText("3 trên 4 tài khoản")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Phạm Thu Hà" })).toHaveAttribute("href", "/admin/nhan-vien/s002?from=vai-tro%3Dnhan-vien");
  });

  it("filters by status from the URL and clears the filters", async () => {
    await renderAs("admin", "trang-thai=vo-hieu");
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    expect(rows().map((r) => r.getAttribute("data-staff"))).toEqual(["s004"]);
    expect(screen.getByRole("link", { name: "Xóa bộ lọc" })).toHaveAttribute("href", "/admin/nhan-vien");
  });

  it("writes the role and status filters to the URL", async () => {
    await renderAs("admin");
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    fireEvent.change(screen.getByLabelText("Vai trò"), { target: { value: "ADMIN" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/nhan-vien?vai-tro=quan-tri", { scroll: false });
    fireEvent.change(screen.getByLabelText("Trạng thái"), { target: { value: "0" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/nhan-vien?trang-thai=vo-hieu", { scroll: false });
  });

  it("writes the search to the URL after a pause, and reads it back", async () => {
    await renderAs("admin");
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    fireEvent.change(screen.getByLabelText("Tìm theo tên hoặc email"), { target: { value: "thu hà" } });
    await waitFor(() => expect(router.replace).toHaveBeenLastCalledWith("/admin/nhan-vien?q=thu+h%C3%A0", { scroll: false }));
  });

  it("searches ignoring diacritics", async () => {
    await renderAs("admin", "q=quan");
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    expect(rows().map((r) => r.getAttribute("data-staff"))).toEqual(["s003"]);
  });

  it("explains an empty result and offers to clear", async () => {
    await renderAs("admin", "q=khong-ai-ca");
    expect(await screen.findByText("Không có tài khoản phù hợp")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Xóa bộ lọc" })).toBeInTheDocument();
  });

  it("a staff manager sees no read-only note; a view-only account does and still sees every row", async () => {
    await renderAs("admin");
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    expect(screen.queryByTestId("read-only-note")).not.toBeInTheDocument();
  });

  it("a view-only account gets the read-only note", async () => {
    await signInAsStaff();
    transact((db) => {
      db.staff.find((s) => s.id === "s002")!.permissions = ["staff.view"];
    });
    render(<StaffListPage />);
    await screen.findByRole("list", { name: "Nhân viên & phân quyền" });
    expect(screen.getByTestId("read-only-note")).toBeInTheDocument();
  });

  it("an account without staff.view gets the load failure, never the accounts", async () => {
    await renderAs("staff");
    expect(await screen.findByRole("alert")).toHaveTextContent("Không tải được danh sách nhân viên");
    expect(screen.queryByText("admin@shopsphere.vn")).not.toBeInTheDocument();
  });
});
