import type { Order } from "@/lib/models/order";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { readDb } from "@/lib/api/mockDb";
import { setup, signInAsAdmin, signInAsStaff, teardown } from "@/lib/api/testkit";
import { transact } from "@/lib/api/transaction";
import { resetRouter, router, pathnameRef } from "@/features/identity/testRouter";
import { DashboardPage } from "./DashboardPage";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => pathnameRef.current }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

beforeEach(() => resetRouter("/admin"));
afterEach(teardown);

async function tile(name: string) {
  return (await screen.findByRole("heading", { level: 2, name })).closest("article")!;
}

describe("DashboardPage", () => {
  it("shows the four figures with their definitions, taken over every order", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    render(<DashboardPage />);
    const orders = readDb().orders;
    const total = await tile("Tổng số đơn hàng");
    expect(within(total).getByText(String(orders.length))).toBeInTheDocument();
    expect(within(total).getByText("Mọi đơn hàng, ở mọi trạng thái.")).toBeInTheDocument();
    const awaiting = await tile("Đơn hàng chờ xử lý");
    expect(within(awaiting).getByText(String(orders.filter((o) => o.status === "CONFIRMED").length))).toBeInTheDocument();
    expect(within(awaiting).getByText(/nhân viên chưa bắt đầu chuẩn bị/)).toBeInTheDocument();
    const delivery = await tile("Đơn hàng đang giao");
    expect(within(delivery).getByText(String(orders.filter((o) => o.status === "SHIPPED").length))).toBeInTheDocument();
    const products = await tile("Tổng số sản phẩm");
    expect(within(products).getByText("40")).toBeInTheDocument();
    expect(within(products).getByText("Không có sản phẩm nào đang ẩn")).toBeInTheDocument();
  });

  it("shows low-stock and out-of-stock SKUs separately, with the definition, linking to the filtered inventory", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    render(<DashboardPage />);
    const panel = (await screen.findByRole("heading", { level: 2, name: "Sản phẩm sắp hết hàng" })).closest("section")!;
    expect(within(panel).getByText(/số lượng có thể bán/)).toBeInTheDocument();
    expect(within(panel).getByRole("link", { name: /SKU sắp hết hàng/ })).toHaveAttribute("href", "/admin/ton-kho?tinh-trang=sap-het");
    expect(within(panel).getByRole("link", { name: /SKU hết hàng/ })).toHaveAttribute("href", "/admin/ton-kho?tinh-trang=het-hang");
  });

  it("links the cards only to screens the staff member may open", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsStaff();
    transact((db) => void (db.staff.find((s) => s.id === "s002")!.permissions = ["dashboard.view", "products.view"]));
    render(<DashboardPage />);
    expect(await screen.findByRole("link", { name: "Tổng số sản phẩm" })).toHaveAttribute("href", "/admin/san-pham");
    expect(screen.queryByRole("link", { name: "Tổng số đơn hàng" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Đơn hàng chờ xử lý" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /SKU sắp hết hàng/ })).not.toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Tổng số đơn hàng" })).toBeInTheDocument();
  });

  it("links every card for the seeded Staff defaults", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsStaff();
    render(<DashboardPage />);
    expect(await screen.findByRole("link", { name: "Tổng số đơn hàng" })).toHaveAttribute("href", "/admin/don-hang");
    expect(screen.getByRole("link", { name: "Đơn hàng đang giao" })).toHaveAttribute("href", "/admin/don-hang?trang-thai=dang-giao-hang");
    expect(screen.getByRole("link", { name: "Đơn hàng chờ xử lý" })).toHaveAttribute("href", "/admin/don-hang?trang-thai=da-xac-nhan");
    // With the fulfilment permission too, each queue tile also opens the work board on its tab.
    const boardLinks = screen.getAllByRole("link", { name: /Mở bảng xử lý giao hàng/ });
    expect(boardLinks.map((a) => a.getAttribute("href"))).toEqual(["/admin/xu-ly-giao-hang", "/admin/xu-ly-giao-hang?tab=dang-giao"]);
    expect(screen.getByRole("link", { name: "Tổng số sản phẩm" })).toHaveAttribute("href", "/admin/san-pham");
  });

  it("a staff member who may only work the board gets the board from the queue tiles", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsStaff();
    transact((db) => void (db.staff.find((s) => s.id === "s002")!.permissions = ["dashboard.view", "fulfilment.manage"]));
    render(<DashboardPage />);
    expect(await screen.findByRole("link", { name: "Đơn hàng chờ xử lý" })).toHaveAttribute("href", "/admin/xu-ly-giao-hang");
    expect(screen.getByRole("link", { name: "Đơn hàng đang giao" })).toHaveAttribute("href", "/admin/xu-ly-giao-hang?tab=dang-giao");
    expect(screen.queryByRole("link", { name: /Mở bảng xử lý giao hàng/ })).not.toBeInTheDocument();
  });

  it("draws orders by status with Vietnamese labels, only statuses that have orders, and a table alternative", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    render(<DashboardPage />);
    const section = (await screen.findByRole("heading", { level: 2, name: "Đơn hàng theo trạng thái" })).closest("section")!;
    const present = new Set(readDb().orders.map((o) => o.status));
    const rows = within(section).getAllByRole("listitem");
    expect(rows).toHaveLength(present.size);
    expect(within(rows[0].parentElement as HTMLElement).getByText("Đang giao hàng")).toBeInTheDocument();
    expect(within(section).getByRole("img")).toHaveAccessibleName(/Biểu đồ thanh số đơn theo trạng thái/);
    fireEvent.click(within(section).getByRole("button", { name: "Xem dạng bảng" }));
    const table = within(section).getByRole("table");
    expect(within(table).getAllByRole("row")).toHaveLength(present.size + 1);
    expect(within(section).getByRole("button", { name: "Ẩn bảng" })).toHaveAttribute("aria-expanded", "true");
  });

  it("draws orders per day for 14 days with an accessible table", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    render(<DashboardPage />);
    const section = (await screen.findByRole("heading", { level: 2, name: "Đơn hàng mỗi ngày" })).closest("section")!;
    expect(within(section).getByRole("img")).toHaveAccessibleName(/Biểu đồ cột số đơn hàng mỗi ngày/);
    fireEvent.click(within(section).getByRole("button", { name: "Xem dạng bảng" }));
    const rows = within(within(section).getByRole("table")).getAllByRole("row");
    expect(rows).toHaveLength(15);
    expect(within(rows[14]).getByRole("rowheader")).toHaveTextContent("12/12");
  });

  it("shows empty states for a database with no orders, never raw codes and never revenue", async () => {
    await setup({ signedIn: false });
    await signInAsAdmin();
    const { container } = render(<DashboardPage />);
    expect(await screen.findByText("Chưa có đơn hàng nào.")).toBeInTheDocument();
    expect(screen.getByText("Chưa có đơn hàng nào trong 14 ngày gần nhất.")).toBeInTheDocument();
    expect((await tile("Tổng số đơn hàng")).textContent).toContain("0");
    expect(container.textContent).not.toMatch(/\b(PENDING_|CONFIRMED|PROCESSING|SHIPPED|COMPLETED|CANCELLED|EXPIRED|REJECTED_|SUCCEEDED|LOW_STOCK|OUT_OF_STOCK)/);
    expect(container.textContent).not.toMatch(/doanh thu|đánh giá|đổi trả|trả hàng|khiếu nại/i);
  });

  it("shows no raw status codes with real data either", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    const { container } = render(<DashboardPage />);
    await screen.findByRole("heading", { name: "Đơn hàng theo trạng thái" });
    expect(container.textContent).not.toMatch(/\b(PENDING_|CONFIRMED|PROCESSING|SHIPPED|COMPLETED|CANCELLED|EXPIRED|REJECTED_|LOW_STOCK|OUT_OF_STOCK|IN_STOCK)/);
  });

  it("shows no figures when the adapter refuses (no dashboard permission)", async () => {
    await setup({ signedIn: false });
    await signInAsStaff();
    transact((db) => void (db.staff.find((s) => s.id === "s002")!.permissions = ["orders.view"]));
    render(<DashboardPage />);
    await waitFor(() => expect(screen.queryByRole("status", { name: "Đang tải số liệu" })).not.toBeInTheDocument());
    expect(screen.queryByRole("heading", { name: "Tổng số đơn hàng" })).not.toBeInTheDocument();
  });

  it("refreshes when the mock database changes", async () => {
    await setup({ signedIn: false });
    await signInAsAdmin();
    render(<DashboardPage />);
    expect((await tile("Tổng số đơn hàng")).textContent).toContain("0");
    transact((db) => {
      db.orders.push({ code: "SS202612120001", status: "CONFIRMED", placedAt: "2026-12-12T03:00:00.000Z" } as unknown as Order);
    });
    await waitFor(async () => expect((await tile("Đơn hàng chờ xử lý")).textContent).toContain("1"));
  });
});
