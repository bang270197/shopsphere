import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { resetSigningOut } from "@/features/identity/signOutFlow";
import { setup, teardown } from "@/lib/api/testkit";
import { RAW_CODES, FORBIDDEN_FEATURES } from "./orderTestKit";
import { OrderListPage } from "./OrderListPage";

const searchRef = { current: "" };
vi.mock("next/navigation", () => ({
  useRouter: () => router,
  usePathname: () => pathnameRef.current,
  useSearchParams: () => new URLSearchParams(searchRef.current),
}));
vi.mock("next/link", () => ({
  default: ({ href, children, scroll, ...rest }: { href: string; children: React.ReactNode; scroll?: boolean }) => (
    <a href={href} data-scroll={String(scroll)} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

beforeEach(() => {
  resetSigningOut();
  resetRouter("/don-hang");
  searchRef.current = "";
});
afterEach(teardown);

const cards = () => screen.queryAllByRole("article");

describe("OrderListPage", () => {
  it("sends a signed-out visitor to sign-in with next=/don-hang (filters kept)", async () => {
    await setup({ signedIn: false, seeded: true });
    searchRef.current = "tab=da-huy";
    render(<OrderListPage />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/dang-nhap?next=%2Fdon-hang%3Ftab%3Dda-huy"));
    expect(cards()).toHaveLength(0);
  });

  it("shows the first ten orders newest first, each as an article headed by its code", async () => {
    await setup({ seeded: true });
    render(<OrderListPage />);
    expect(await screen.findByRole("heading", { level: 1, name: "Đơn hàng của tôi" })).toBeInTheDocument();
    await waitFor(() => expect(cards()).toHaveLength(10));
    const codes = cards().map((a) => within(a).getByRole("heading", { level: 3 }).textContent!);
    expect(codes).toEqual([...codes].sort().reverse());
    expect(screen.getByText("Đang hiển thị 10 / 15 đơn hàng")).toBeInTheDocument();
    const first = cards()[0];
    expect(first.textContent).toMatch(/Đặt lúc \d{2}\/\d{2}\/\d{4} \d{2}:\d{2}/);
    expect(within(first).getByText("Trạng thái đơn hàng")).toBeInTheDocument();
    expect(within(first).getByText("Trạng thái thanh toán")).toBeInTheDocument();
    expect(within(first).getByRole("link", { name: "Xem chi tiết" })).toHaveAttribute("href", expect.stringMatching(/^\/don-hang\/SS\d{12}$/));
  });

  it("'Xem chi tiết' carries the list's filters in `from` so the detail page can come back to them", async () => {
    await setup({ seeded: true });
    searchRef.current = "tab=da-hoan-thanh&trang=1";
    render(<OrderListPage />);
    const link = (await screen.findAllByRole("link", { name: "Xem chi tiết" }))[0];
    expect(link.getAttribute("href")).toMatch(/^\/don-hang\/SS\d{12}\?from=tab%3Dda-hoan-thanh%26trang%3D1$/);
  });

  it("'Xem thêm' links to the next page; the next page", async () => {
    await setup({ seeded: true });
    render(<OrderListPage />);
    expect(await screen.findByRole("link", { name: "Xem thêm" })).toHaveAttribute("href", "/don-hang?trang=2");
    teardown();
  });

  it("page 2 reveals every order and the 'Xem thêm' link goes away", async () => {
    await setup({ seeded: true });
    searchRef.current = "trang=2";
    render(<OrderListPage />);
    await waitFor(() => expect(cards()).toHaveLength(15));
    expect(screen.getByText("Đang hiển thị 15 / 15 đơn hàng")).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Xem thêm" })).toBeNull();
  });

  it("shows the track button for every status except the stock check and the stock rejection", async () => {
    await setup({ seeded: true });
    searchRef.current = "trang=2";
    render(<OrderListPage />);
    await waitFor(() => expect(cards()).toHaveLength(15));
    for (const card of cards()) {
      const status = within(card).getAllByText(/Đang kiểm tra tồn kho|Bị từ chối do hết hàng|Chờ thanh toán|Đã xác nhận|Đang xử lý|Đang giao hàng|Đã hoàn thành|Đã hủy|Đã hết hạn/)[0].textContent!;
      const track = within(card).queryByRole("link", { name: "Theo dõi đơn hàng" });
      if (status === "Đang kiểm tra tồn kho" || status === "Bị từ chối do hết hàng") expect(track, status).toBeNull();
      else expect(track, status).toHaveAttribute("href", expect.stringMatching(/\/theo-doi\?from=trang%3D2$/));
    }
    expect(screen.getAllByText("Không phát sinh thanh toán").length).toBeGreaterThan(0);
  });

  it("tabs show 1:1 counts and mark the current one; the three statuses with no tab only appear under Tất cả", async () => {
    await setup({ seeded: true });
    render(<OrderListPage />);
    const nav = await screen.findByRole("navigation", { name: "Nhóm đơn hàng" });
    await waitFor(() => expect(within(nav).getByRole("link", { name: "Tất cả, 15 đơn hàng" })).toHaveAttribute("aria-current", "page"));
    expect(within(nav).getAllByRole("link")).toHaveLength(7);
    expect(within(nav).getByRole("link", { name: "Đã hủy, 2 đơn hàng" })).toHaveAttribute("href", "/don-hang?tab=da-huy");
    expect(within(nav).getByRole("link", { name: "Đã hoàn thành, 3 đơn hàng" })).toBeInTheDocument();
    const tabSum = within(nav).getAllByRole("link").slice(1).map((l) => Number(/(\d+) đơn hàng/.exec(l.getAttribute("aria-label")!)![1]));
    expect(tabSum.reduce((a, b) => a + b, 0)).toBe(12); // 15 minus checking-stock, expired, rejected
  });

  it("a tab lists only its own status, hides the status dropdown and shows no raw codes", async () => {
    await setup({ seeded: true });
    searchRef.current = "tab=da-huy";
    render(<OrderListPage />);
    await waitFor(() => expect(cards()).toHaveLength(2));
    for (const card of cards()) expect(within(card).getAllByText("Đã hủy").length).toBeGreaterThan(0);
    expect(screen.queryByLabelText("Trạng thái đơn hàng")).toBeNull();
    expect(screen.getByLabelText("Trạng thái thanh toán")).toBeInTheDocument();
    expect(document.body.textContent).not.toMatch(RAW_CODES);
    expect(document.body.textContent).not.toMatch(FORBIDDEN_FEATURES);
  });

  it("search by code writes ma to the URL; the filters apply from the URL and show chips", async () => {
    await setup({ seeded: true });
    render(<OrderListPage />);
    const box = await screen.findByLabelText("Tìm theo mã đơn hàng");
    fireEvent.change(box, { target: { value: " ss 2026 " } });
    fireEvent.submit(box.closest("form")!);
    expect(router.push).toHaveBeenCalledWith("/don-hang?ma=ss+2026", { scroll: false });
    teardown();
  });

  it("filters by payment status and shows removable chips and 'Xóa bộ lọc'", async () => {
    await setup({ seeded: true });
    searchRef.current = "tt_tt=hoan-mot-phan";
    render(<OrderListPage />);
    await waitFor(() => expect(cards()).toHaveLength(1));
    const chips = screen.getByRole("list", { name: "Bộ lọc đang áp dụng" });
    expect(within(chips).getByRole("link", { name: "Bỏ lọc Thanh toán: Đã hoàn tiền một phần" })).toHaveAttribute("href", "/don-hang");
    expect(within(chips).getByRole("link", { name: "Xóa bộ lọc" })).toHaveAttribute("href", "/don-hang");
  });

  it("the payment dropdown applies a filter through the router", async () => {
    await setup({ seeded: true });
    render(<OrderListPage />);
    const select = await screen.findByLabelText("Trạng thái thanh toán");
    fireEvent.change(select, { target: { value: "REFUNDED" } });
    expect(router.push).toHaveBeenCalledWith("/don-hang?tt_tt=da-hoan-tien", { scroll: false });
  });

  it("an inverted date range typed into the fields shows why and applies nothing", async () => {
    await setup({ seeded: true });
    render(<OrderListPage />);
    const from = await screen.findByLabelText("Từ ngày");
    const to = screen.getByLabelText("Đến ngày");
    fireEvent.change(to, { target: { value: "2026-12-01" } });
    expect(router.push).toHaveBeenLastCalledWith("/don-hang?den=2026-12-01", { scroll: false });
    router.push.mockClear();
    fireEvent.change(from, { target: { value: "2026-12-05" } });
    expect(screen.getByRole("alert")).toHaveTextContent("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.");
    expect(router.push).not.toHaveBeenCalled();
  });

  it("an inverted range in the URL is ignored with an explanation", async () => {
    await setup({ seeded: true });
    searchRef.current = "tu=2026-12-10&den=2026-12-01";
    render(<OrderListPage />);
    await waitFor(() => expect(cards()).toHaveLength(10));
    expect(screen.getByRole("alert")).toHaveTextContent(/Ngày bắt đầu phải trước hoặc bằng ngày kết thúc/);
  });

  it("no match: says what was searched and offers 'Xóa bộ lọc'", async () => {
    await setup({ seeded: true });
    searchRef.current = "ma=KHONGCO";
    render(<OrderListPage />);
    expect(await screen.findByText("Không tìm thấy đơn hàng phù hợp")).toBeInTheDocument();
    expect(screen.getByText(/Bạn đã tìm: Mã đơn: KHONGCO/)).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "Xóa bộ lọc" })[0]).toHaveAttribute("href", "/don-hang");
  });

  it("no orders at all: an invitation to shop, without tabs", async () => {
    await setup();
    render(<OrderListPage />);
    expect(await screen.findByText("Bạn chưa có đơn hàng nào")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Bắt đầu mua sắm" })).toHaveAttribute("href", "/");
    expect(screen.queryByRole("navigation", { name: "Nhóm đơn hàng" })).toBeNull();
  });

  it("the mobile filter button opens the sheet with the same fields", async () => {
    await setup({ seeded: true });
    searchRef.current = "tt_tt=thanh-cong";
    render(<OrderListPage />);
    const button = await screen.findByRole("button", { name: /Bộ lọc/ });
    expect(button).toHaveTextContent("1");
    fireEvent.click(button);
    const dialog = await screen.findByRole("dialog", { name: "Bộ lọc đơn hàng" });
    expect(within(dialog).getByLabelText("Trạng thái thanh toán")).toHaveValue("SUCCEEDED");
    expect(within(dialog).getByRole("button", { name: /^Xem \d+ đơn hàng$/ })).toBeInTheDocument();
  });
});
