import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { FORBIDDEN_FEATURES, RAW_CODES } from "@/features/order/orderTestKit";
import { listAddresses } from "@/lib/api/identity";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { readDb, writeDb } from "@/lib/api/mockDb";
import { placeOrder } from "@/lib/api/orders";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "@/lib/api/testkit";
import { AdminOrderListPage } from "./AdminOrderListPage";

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
  resetRouter("/admin/don-hang");
  search.current = new URLSearchParams();
  fx = await setup({ seeded: true });
});
afterEach(teardown);

async function renderAs(role: "admin" | "staff", query = "") {
  await (role === "admin" ? signInAsAdmin() : signInAsStaff());
  search.current = new URLSearchParams(query);
  render(<AdminOrderListPage />);
  await screen.findByRole("list", { name: "Đơn hàng" }).catch(() => undefined);
}
const rows = () => screen.getByRole("list", { name: "Đơn hàng" }).querySelectorAll("li[data-order]");

describe("the list", () => {
  it("shows every seeded order newest first with code, date, customer, items summary, total and two separate badges", async () => {
    await renderAs("admin");
    expect(rows()).toHaveLength(15);
    const first = rows()[0] as HTMLElement;
    expect(within(first).getByText(/^SS\d{12}$/)).toBeInTheDocument();
    expect(within(first).getByText("Nguyễn Minh Anh")).toBeInTheDocument();
    expect(within(first).getByText("0901234567")).toBeInTheDocument();
    expect(first.querySelector('[data-cell="items"]')?.textContent).toMatch(/\S/);
    expect(first.querySelector('[data-cell="total"]')?.textContent).toMatch(/₫$/);
    expect(within(first).getByText(/^Trạng thái đơn hàng:/)).toBeInTheDocument();
    expect(within(first).getByText(/^Thanh toán:/)).toBeInTheDocument();
    expect(screen.getByText("15 đơn hàng")).toBeInTheDocument();
  });

  it("summarises several lines as 'Tên và N sản phẩm khác'", async () => {
    await renderAs("admin");
    const summaries = [...rows()].map((r) => r.querySelector('[data-cell="items"]')?.textContent ?? "");
    expect(summaries.some((s) => /^.+ và \d+ sản phẩm khác$/.test(s))).toBe(true);
  });

  it("never prints a raw code and never mentions reviews, returns or complaints", async () => {
    await renderAs("admin");
    const text = document.body.textContent ?? "";
    expect(text).not.toMatch(RAW_CODES);
    expect(text).not.toMatch(FORBIDDEN_FEATURES);
  });

  it("lists the nine order statuses as chips with counts that add up, and each links to its own address", async () => {
    await renderAs("admin");
    const nav = screen.getByRole("navigation", { name: "Lọc theo trạng thái đơn hàng" });
    const chips = within(nav).getAllByRole("link");
    expect(chips).toHaveLength(10);
    expect(within(nav).getByRole("link", { name: /^Tất cả\s*15$/ })).toHaveAttribute("aria-current", "true");
    const sum = chips.slice(1).reduce((s, c) => s + Number(c.textContent?.match(/(\d+)$/)?.[1]), 0);
    expect(sum).toBe(15);
    expect(within(nav).getByRole("link", { name: /^Đã hủy/ })).toHaveAttribute("href", "/admin/don-hang?trang-thai=da-huy");
  });

  it("is driven by the address: status + payment + method filter the rows and the right chip is current", async () => {
    await renderAs("admin", "trang-thai=da-hoan-thanh&thanh-toan=thanh-cong");
    const shown = [...rows()];
    expect(shown.length).toBeGreaterThan(0);
    for (const r of shown) {
      expect(within(r as HTMLElement).getByText("Đã hoàn thành")).toBeInTheDocument();
      expect(within(r as HTMLElement).getByText("Thanh toán thành công")).toBeInTheDocument();
    }
    expect(screen.getByRole("link", { name: /^Đã hoàn thành/ })).toHaveAttribute("aria-current", "true");
    expect(screen.getByLabelText("Trạng thái thanh toán")).toHaveValue("SUCCEEDED");
  });

  it("searches: typing writes the address after a pause; the address filters by name, phone or code", async () => {
    await renderAs("admin");
    fireEvent.change(screen.getByLabelText("Tìm đơn hàng"), { target: { value: " Minh Anh " } });
    await waitFor(() => expect(router.replace).toHaveBeenLastCalledWith("/admin/don-hang?q=Minh+Anh", { scroll: false }));
  });

  it.each([
    ["q=minh+anh", 15],
    ["q=0901234567", 15],
    ["q=khongcoai", 0],
    ["q=0999999999", 0],
  ])("search %s gives %i rows", async (query, count) => {
    await renderAs("admin", query);
    if (count === 0) expect(await screen.findByText("Không có đơn hàng phù hợp")).toBeInTheDocument();
    else expect(rows()).toHaveLength(count);
  });

  it("finds one order by its code (any case)", async () => {
    await signInAsAdmin();
    const code = readDb().orders[0].code;
    search.current = new URLSearchParams({ q: code.toLowerCase() });
    render(<AdminOrderListPage />);
    expect(await screen.findByText("1 đơn hàng")).toBeInTheDocument();
    expect(rows()[0]).toHaveAttribute("data-order", code);
  });

  it("changes the address for the payment and method filters, the dates and the chips", async () => {
    await renderAs("admin");
    fireEvent.change(screen.getByLabelText("Trạng thái thanh toán"), { target: { value: "REFUNDED" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/don-hang?thanh-toan=da-hoan-tien", { scroll: false });
    fireEvent.change(screen.getByLabelText("Phương thức"), { target: { value: "COD" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/don-hang?hinh-thuc=cod", { scroll: false });
    fireEvent.change(screen.getByLabelText("Đặt từ ngày"), { target: { value: "2026-12-01" } });
    expect(router.replace).toHaveBeenLastCalledWith("/admin/don-hang?tu=2026-12-01", { scroll: false });
  });

  it("an inverted date range explains itself and applies nothing", async () => {
    await renderAs("admin");
    fireEvent.change(screen.getByLabelText("Đặt từ ngày"), { target: { value: "2026-12-10" } });
    router.replace.mockClear();
    fireEvent.change(screen.getByLabelText("Đến ngày"), { target: { value: "2026-12-01" } });
    expect(screen.getByRole("alert")).toHaveTextContent("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.");
    expect(router.replace).not.toHaveBeenCalled();
  });

  it("the date filter keeps only orders placed in the range", async () => {
    await renderAs("admin", "tu=2026-12-11&den=2026-12-12");
    expect(rows().length).toBeGreaterThan(0);
    expect(rows().length).toBeLessThan(15);
  });

  it("combined filters with no match say so and offer to clear them", async () => {
    await renderAs("admin", "trang-thai=da-huy&hinh-thuc=truc-tuyen&thanh-toan=het-han");
    expect(await screen.findByText("Không có đơn hàng phù hợp")).toBeInTheDocument();
    screen.getAllByRole("link", { name: "Xóa bộ lọc" }).forEach((a) => expect(a).toHaveAttribute("href", "/admin/don-hang"));
  });

  it("detail links carry the current filters so the back link returns to the same list", async () => {
    await renderAs("admin", "trang-thai=da-huy");
    const code = (rows()[0] as HTMLElement).dataset.order!;
    expect(within(rows()[0] as HTMLElement).getAllByRole("link")[0]).toHaveAttribute("href", `/admin/don-hang/${code}?from=trang-thai%3Dda-huy`);
  });

  it("pages with 'Xem thêm' beyond twenty orders", async () => {
    await signInAsAdmin();
    const [address] = await listAddresses();
    for (let i = 0; i < 6; i += 1) await placeOrder({ lines: [{ productId: "p004", quantity: 1 }], addressId: address.id, paymentMethod: "COD", idempotencyKey: `k${i}` });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<AdminOrderListPage />);
    expect(await screen.findByText("Đang hiển thị 20 / 21 đơn hàng")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Xem thêm (1)" }));
    expect(router.replace).toHaveBeenLastCalledWith("/admin/don-hang?trang=2", { scroll: false });
  });

  it("shows a load error with retry when the staff session is gone", async () => {
    render(<AdminOrderListPage />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Không tải được đơn hàng");
    expect(screen.getByRole("button", { name: "Tải lại" })).toBeInTheDocument();
  });

  it("an empty shop says so", async () => {
    await teardown();
    fx = await setup({ seeded: false });
    await signInAsAdmin();
    render(<AdminOrderListPage />);
    expect(await screen.findByText("Chưa có đơn hàng nào")).toBeInTheDocument();
  });

  it("warns about orders whose stored snapshot failed verification", async () => {
    await signInAsAdmin();
    const db = structuredClone(readDb());
    db.orders[0].total += 1;
    writeDb(db);
    render(<AdminOrderListPage />);
    expect(await screen.findByText(/1 đơn hàng không hiển thị/)).toBeInTheDocument();
  });
});

describe("permissions", () => {
  it("shows no read-only note to someone who can manage orders", async () => {
    await renderAs("admin");
    expect(screen.queryByTestId("read-only-note")).not.toBeInTheDocument();
  });

  it("a staff account with orders.view only reads the list and is told why nothing can be changed", async () => {
    await signInAsAdmin();
    const db = structuredClone(readDb());
    db.staff.find((s) => s.email === "thuha@shopsphere.vn")!.permissions = ["orders.view"];
    writeDb(db);
    await renderAs("staff");
    expect(rows()).toHaveLength(15);
    expect(screen.getByTestId("read-only-note")).toHaveTextContent("Xử lý đơn hàng");
  });
});
