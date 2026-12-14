import { act, fireEvent, render, renderHook, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { advanceOrder, fastForward, getOrder, listAddresses, listOrders, markCodPaid, placeOrder, reportPaymentResult, signIn, signOut, signUp } from "@/lib/api";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import type { Order, OrderLineInput, PaymentMethod } from "@/lib/models/order";
import { canTrackOrder } from "@/lib/orderRules";
import { OrderPage } from "./OrderPage";
import { FORBIDDEN_FEATURES, RAW_CODES } from "./orderTestKit";
import { TrackingPage } from "./TrackingPage";
import { REFRESH_MS, useRefreshWhileVisible } from "./useRefreshWhileVisible";

const router = { push: vi.fn(), replace: vi.fn() };
const search = { current: "" };
vi.mock("next/navigation", () => ({ useRouter: () => router, useSearchParams: () => new URLSearchParams(search.current) }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

const LONG = { timeout: 4000 };
const LINES: OrderLineInput[] = [{ productId: "p004", quantity: 2 }];

let fx: Fixture;
beforeEach(async () => {
  vi.clearAllMocks();
  search.current = "";
  fx = await setup();
});
afterEach(teardown);

async function place(method: PaymentMethod): Promise<Order> {
  const [address] = await listAddresses();
  const o = await placeOrder({ lines: LINES, addressId: address.id, paymentMethod: method });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return o;
}
/** Waits until the page has loaded (its h1 is there). */
const banner = () => screen.findByRole("heading", { level: 1 }, LONG);
const heading = (name: string | RegExp) => screen.findByRole("heading", { name }, LONG);
const region = (name: string) => screen.getByRole("region", { name });
const stepItems = () => screen.queryAllByRole("listitem").filter((li) => li.hasAttribute("data-step-state"));
const click = (name: string | RegExp) => fireEvent.click(screen.getByRole("button", { name }));

describe("tracking page: layout", () => {
  it("h1 with the code, the two header links, two separate status cards and the state banner", async () => {
    const o = await place("COD");
    render(<TrackingPage code={o.code} />);
    expect(await heading(new RegExp(`Theo dõi đơn hàng\\s*${o.code}`))).toHaveProperty("tagName", "H1");
    expect(screen.getAllByRole("heading", { level: 1 })).toHaveLength(1);
    expect(screen.getByRole("link", { name: "Xem chi tiết đơn hàng" })).toHaveAttribute("href", `/don-hang/${o.code}`);
    expect(screen.getByRole("link", { name: /Quay lại danh sách/ })).toHaveAttribute("href", "/don-hang");
    expect(within(region("Trạng thái đơn hàng")).getByText("Đã xác nhận")).toBeInTheDocument();
    const pay = within(region("Trạng thái thanh toán"));
    expect(pay.getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(pay.getByText("Thanh toán khi nhận hàng (COD)")).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 2, name: "Đặt hàng thành công" })).toBeInTheDocument();
  });

  it("confirmed COD: banner plus 'Lịch sử cập nhật', no delivery steps, not even as 'chưa diễn ra', no shipping card", async () => {
    const o = await place("COD");
    render(<TrackingPage code={o.code} />);
    await banner();
    expect(stepItems()).toHaveLength(0);
    expect(screen.queryByText("Chưa diễn ra")).toBeNull();
    expect(screen.queryByRole("heading", { name: "Tiến trình giao hàng" })).toBeNull();
    expect(screen.queryByRole("heading", { name: "Thông tin vận chuyển" })).toBeNull();
    const history = within(region("Lịch sử cập nhật")).getAllByRole("listitem");
    expect(history.map((li) => li.textContent)).toEqual([expect.stringMatching(/^Đang kiểm tra tồn kho/), expect.stringMatching(/^Đã xác nhận/)]);
  });

  it("does not offer track, cancel or shopping; the pay action only while a Mock hold is valid", async () => {
    const cod = await place("COD");
    const { unmount } = render(<TrackingPage code={cod.code} />);
    await banner();
    expect(screen.queryByRole("button", { name: "Hủy đơn hàng" })).toBeNull();
    expect(screen.queryByRole("link", { name: /Theo dõi đơn hàng$/ })).toBeNull();
    expect(screen.queryByRole("link", { name: /Thanh toán/ })).toBeNull();
    unmount();
    const mock = await place("MOCK_PAYMENT");
    render(<TrackingPage code={mock.code} />);
    expect(await screen.findByRole("link", { name: "Thanh toán ngay" }, LONG)).toHaveAttribute("href", `/thanh-toan/cong-thanh-toan/${mock.code}`);
  });
});

describe("tracking page: live walk through the stages (COD, shipping info entered)", () => {
  it("confirmed, processing, shipped with carrier and code, completed with COD collected", async () => {
    const o = await place("COD");
    render(<TrackingPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(stepItems()).toHaveLength(0);

    click("Chuyển sang Đang xử lý");
    await heading("Đơn hàng đang được xử lý");
    expect(stepItems().map((li) => li.getAttribute("data-step-state"))).toEqual(["done", "current", "upcoming", "upcoming"]);
    expect(stepItems()[1]).toHaveAttribute("aria-current", "step");
    expect(stepItems().filter((li) => li.hasAttribute("aria-current"))).toHaveLength(1);
    expect(screen.queryByRole("heading", { name: "Thông tin vận chuyển" })).toBeNull();
    expect(within(stepItems()[0]).getByText("Đã hoàn thành")).toBeInTheDocument();
    expect(within(stepItems()[1]).getByText("Đang diễn ra")).toBeInTheDocument();
    expect(within(stepItems()[3]).getByText("Chưa diễn ra")).toBeInTheDocument();
    expect(within(stepItems()[3]).getByText("—")).toBeInTheDocument();
    expect(within(stepItems()[0]).getByText(/^12\/12\/2026 /)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Đơn vị vận chuyển/), { target: { value: "Giao Hàng Nhanh" } });
    fireEvent.change(screen.getByLabelText(/Mã vận đơn/), { target: { value: "GHN123456" } });
    fireEvent.change(screen.getByLabelText(/Ngày giao dự kiến/), { target: { value: "2026-12-15" } });
    click("Chuyển sang Đang giao hàng");
    await heading("Đơn hàng đang được giao");
    expect(stepItems().map((li) => li.getAttribute("data-step-state"))).toEqual(["done", "done", "current", "upcoming"]);
    const card = within(region("Thông tin vận chuyển"));
    expect(card.getByText("Giao Hàng Nhanh")).toBeInTheDocument();
    expect(card.getByTestId("tracking-code")).toHaveTextContent("GHN123456");
    expect(card.getByText("15/12/2026")).toBeInTheDocument();
    expect(card.getByRole("button", { name: /Sao chép/ })).toBeInTheDocument();
    expect(card.queryByRole("link")).toBeNull();
    expect(within(region("Trạng thái thanh toán")).getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(screen.getByTestId("stage-announcer")).toHaveTextContent("Đơn hàng đã chuyển sang bước: Đang giao hàng.");

    click("Chuyển sang Đã hoàn thành");
    await heading("Đơn hàng đã hoàn thành");
    expect(stepItems().every((li) => li.getAttribute("data-step-state") === "done")).toBe(true);
    expect(stepItems().some((li) => li.hasAttribute("aria-current"))).toBe(false);
    expect(within(region("Trạng thái thanh toán")).getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(screen.getByText("Cửa hàng chưa ghi nhận khoản thu tiền khi nhận hàng.")).toBeInTheDocument();

    await markCodPaid(o.code);
    await waitFor(() => expect(within(region("Trạng thái thanh toán")).getByText("Thanh toán thành công")).toBeInTheDocument());
  });

  it("shipped without any shipping data: no carrier, code or date text anywhere, and the honest empty note", async () => {
    const o = await place("COD");
    await advanceOrder(o.code, "PROCESSING");
    render(<TrackingPage code={o.code} />);
    await heading("Đơn hàng đang được xử lý");
    click("Chuyển sang Đang giao hàng");
    await heading("Đơn hàng đang được giao");
    const card = region("Thông tin vận chuyển");
    expect(within(card).getByTestId("shipping-empty")).toHaveTextContent("Chưa có thông tin vận chuyển. Chúng tôi sẽ cập nhật ngay khi đơn vị vận chuyển tiếp nhận.");
    expect(card.querySelector("dl")).toBeNull();
    expect(within(card).queryByRole("button")).toBeNull();
    expect(document.body.textContent).not.toMatch(/Giao Hàng|Viettel|GHN|GHTK|VTP|Mã vận đơn|Dự kiến giao/);
    expect((await getOrder(o.code)).shipping).toEqual({ method: "Giao hàng tiêu chuẩn" });
  });

  it("the tracking code is copied to the clipboard and the copy is announced", async () => {
    const o = await place("COD");
    await advanceOrder(o.code, "PROCESSING");
    await advanceOrder(o.code, "SHIPPED", { trackingCode: "GHN777" });
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    render(<TrackingPage code={o.code} />);
    await heading("Đơn hàng đang được giao");
    fireEvent.click(screen.getByRole("button", { name: /Sao chép/ }));
    await waitFor(() => expect(writeText).toHaveBeenCalledWith("GHN777"));
    expect(await screen.findByText("Đã sao chép")).toBeInTheDocument();
    const card = within(region("Thông tin vận chuyển"));
    expect(card.queryByText("Đơn vị vận chuyển")).toBeNull();
    expect(card.queryByText("Dự kiến giao")).toBeNull();
  });
});

describe("tracking page: cancelled and expired", () => {
  it("cancelled by staff during processing: steps reached, one terminal node with who, time and reason, no upcoming step", async () => {
    const o = await place("COD");
    await advanceOrder(o.code, "PROCESSING");
    render(<TrackingPage code={o.code} />);
    await heading("Đơn hàng đang được xử lý");
    fireEvent.change(screen.getByLabelText(/Lý do hủy/), { target: { value: "Sản phẩm bị lỗi" } });
    click("Cửa hàng hủy đơn");
    await heading("Đơn hàng đã hủy");
    const items = stepItems();
    expect(items.map((li) => li.getAttribute("data-step-state"))).toEqual(["done", "done", "terminal"]);
    expect(screen.queryByText("Chưa diễn ra")).toBeNull();
    expect(items.some((li) => li.hasAttribute("aria-current"))).toBe(false);
    const end = within(items[2]);
    expect(end.getByText("Đã hủy")).toBeInTheDocument();
    expect(end.getByText("Cửa hàng đã hủy đơn hàng.")).toBeInTheDocument();
    expect(end.getByText("Lý do: Sản phẩm bị lỗi")).toBeInTheDocument();
    expect(end.getByText(/^12\/12\/2026 /)).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Thông tin vận chuyển" })).toBeNull();
  });

  it("cancelled before processing shows the history list ending in 'Đã hủy' and the reason on the banner, no steps", async () => {
    const o = await place("COD");
    await advanceOrder(o.code, "CANCELLED", { reason: "Không liên lạc được" });
    render(<TrackingPage code={o.code} />);
    await heading("Đơn hàng đã hủy");
    expect(stepItems()).toHaveLength(0);
    expect(within(region("Lịch sử cập nhật")).getAllByRole("listitem").at(-1)).toHaveTextContent(/^Đã hủy/);
    expect(screen.getByText("Lý do: Không liên lạc được")).toBeInTheDocument();
    expect(screen.getByText(/Cửa hàng đã hủy đơn hàng lúc/)).toBeInTheDocument();
    expect(within(region("Trạng thái thanh toán")).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
  });

  it("a paid order cancelled shows the refund in the payment card", async () => {
    const o = await place("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    await advanceOrder(o.code, "CANCELLED");
    render(<TrackingPage code={o.code} />);
    await heading("Đơn hàng đã hủy");
    const pay = within(region("Trạng thái thanh toán"));
    expect(pay.getByText("Đã hoàn tiền")).toBeInTheDocument();
    expect(pay.getByText(/Đã hoàn 1?\d*\.?\d+₫ lúc/)).toBeInTheDocument();
  });
});

describe("tracking page: Mock Payment hold", () => {
  it("counts the hold down, offers 'Thanh toán lại' after a failed attempt, and flips to expired by itself at zero", async () => {
    const o = await place("MOCK_PAYMENT");
    render(<TrackingPage code={o.code} />);
    await heading("Đơn hàng đang chờ thanh toán");
    expect(screen.getByTestId("hold-countdown")).toHaveTextContent(/^\d\d:\d\d$/);
    await reportPaymentResult(o.code, "failure");
    expect(await screen.findByRole("link", { name: "Thanh toán lại" }, LONG)).toBeInTheDocument();
    await heading("Thanh toán không thành công");
    await fastForward(15 * 60_000);
    await heading("Đơn hàng đã hết hạn");
    expect(screen.queryByTestId("hold-countdown")).toBeNull();
    expect(screen.queryByRole("link", { name: /Thanh toán (lại|ngay)/ })).toBeNull();
    expect(screen.getByText("Đơn hàng không còn hiệu lực nên không thể thanh toán lại.")).toBeInTheDocument();
    expect(screen.getByText("Lý do: Hết thời gian giữ hàng mà chưa thanh toán.")).toBeInTheDocument();
    expect(stepItems()).toHaveLength(0);
    expect(within(region("Lịch sử cập nhật")).getAllByRole("listitem").at(-1)).toHaveTextContent(/^Đã hết hạn/);
    expect(within(region("Trạng thái thanh toán")).getByText("Thanh toán hết hạn")).toBeInTheDocument();
  });
});

describe("tracking page: access and routing", () => {
  it("another customer's order reads exactly like a code that does not exist", async () => {
    const o = await place("COD");
    await signOut();
    await signUp({ name: "Trần Văn B", email: "b@example.vn", phone: "0912345678", password: "matkhau456" });
    const mine = render(<TrackingPage code={o.code} />);
    expect(await screen.findByRole("heading", { name: "Không tìm thấy đơn hàng" })).toBeInTheDocument();
    const text = mine.container.textContent;
    expect(screen.queryByText(o.code)).toBeNull();
    mine.unmount();
    render(<TrackingPage code="SS000000000000" />);
    expect(await screen.findByRole("heading", { name: "Không tìm thấy đơn hàng" })).toBeInTheDocument();
    expect(document.body.textContent).toBe(text);
  });

  it("a signed-out visitor goes to sign-in and comes back to the tracking page", async () => {
    const o = await place("COD");
    await signOut();
    search.current = `from=${encodeURIComponent("tab=da-xac-nhan")}`;
    render(<TrackingPage code={o.code} />);
    const next = `/don-hang/${o.code}/theo-doi?from=${encodeURIComponent("tab=da-xac-nhan")}`;
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/dang-nhap?next=${encodeURIComponent(next)}`));
    expect(screen.queryByText(o.code)).toBeNull();
    await signIn({ identifier: "minhanh@example.vn", password: "matkhau123" });
  });

  it("an order still being checked for stock goes to the detail page, which explains it", async () => {
    const [address] = await listAddresses();
    const checking = await placeOrder({ lines: LINES, addressId: address.id, paymentMethod: "COD" });
    search.current = `from=${encodeURIComponent("tab=da-xac-nhan")}`;
    render(<TrackingPage code={checking.code} />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/don-hang/${checking.code}?from=${encodeURIComponent("tab=da-xac-nhan")}`));
    expect(screen.queryByRole("heading", { level: 1, name: /Theo dõi/ })).toBeNull();
  });

  it("an order refused for stock goes to the detail page too", async () => {
    const o = await place("COD");
    const db = JSON.parse(fx.storage.getItem("shopsphere.mock-db")!);
    db.shipped.p004 = 10_000;
    fx.storage.setItem("shopsphere.mock-db", JSON.stringify(db));
    render(<TrackingPage code={o.code} />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/don-hang/${o.code}`));
    expect(screen.queryByRole("heading", { level: 1, name: /Theo dõi/ })).toBeNull();
  });

  it("respects `from`: the list link and the detail link keep the customer's filters; junk is dropped", async () => {
    const o = await place("COD");
    search.current = `from=${encodeURIComponent("tab=da-xac-nhan&tt_tt=cho-thanh-toan&trang=2")}`;
    const { unmount } = render(<TrackingPage code={o.code} />);
    await heading("Đặt hàng thành công");
    const list = "/don-hang?tab=da-xac-nhan&tt_tt=cho-thanh-toan&trang=2";
    expect(screen.getByRole("link", { name: /Quay lại danh sách/ })).toHaveAttribute("href", list);
    expect(screen.getByRole("link", { name: "Xem chi tiết đơn hàng" })).toHaveAttribute("href", `/don-hang/${o.code}?from=${encodeURIComponent(list.slice("/don-hang?".length))}`);
    unmount();
    search.current = `from=${encodeURIComponent("https://evil.example/phish")}`;
    render(<TrackingPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(screen.getByRole("link", { name: /Quay lại danh sách/ })).toHaveAttribute("href", "/don-hang");
    expect(screen.getByRole("link", { name: "Xem chi tiết đơn hàng" })).toHaveAttribute("href", `/don-hang/${o.code}`);
  });

  it("the detail page's tracking link carries the filters to the tracking page", async () => {
    const o = await place("COD");
    search.current = `from=${encodeURIComponent("tab=da-xac-nhan")}`;
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(screen.getByRole("link", { name: "Theo dõi đơn hàng" })).toHaveAttribute("href", `/don-hang/${o.code}/theo-doi?from=${encodeURIComponent("tab=da-xac-nhan")}`);
  });
});

describe("tracking page: freshness", () => {
  it("re-reads while the tab is visible and on focus, not while hidden", () => {
    vi.useFakeTimers();
    try {
      const refresh = vi.fn();
      renderHook(() => useRefreshWhileVisible(refresh));
      vi.advanceTimersByTime(REFRESH_MS * 2);
      expect(refresh).toHaveBeenCalledTimes(2);
      act(() => void window.dispatchEvent(new Event("focus")));
      expect(refresh).toHaveBeenCalledTimes(3);
      const visibility = vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
      vi.advanceTimersByTime(REFRESH_MS * 3);
      act(() => void window.dispatchEvent(new Event("focus")));
      expect(refresh).toHaveBeenCalledTimes(3);
      visibility.mockRestore();
    } finally {
      vi.useRealTimers();
    }
  });

  it("the live region stays silent at first and announces the new stage when it changes", async () => {
    const o = await place("COD");
    await advanceOrder(o.code, "PROCESSING");
    render(<TrackingPage code={o.code} />);
    await heading("Đơn hàng đang được xử lý");
    const live = screen.getByTestId("stage-announcer");
    expect(live).toHaveAttribute("aria-live", "polite");
    expect(live).toBeEmptyDOMElement();
    await advanceOrder(o.code, "SHIPPED", {});
    await heading("Đơn hàng đang được giao");
    await waitFor(() => expect(live).toHaveTextContent("Đơn hàng đã chuyển sang bước: Đang giao hàng."));
  });
});

describe("tracking page: the demo orders in every status", () => {
  it("every seeded order renders by the rules: steps only once processing began, no raw codes, no left-out features", async () => {
    teardown();
    await setup({ seeded: true });
    const { items } = await listOrders({ limit: 50 });
    expect(items).toHaveLength(15);
    let tracked = 0;
    for (const order of items) {
      if (!canTrackOrder(order)) {
        const { unmount } = render(<TrackingPage code={order.code} />);
        await waitFor(() => expect(router.replace).toHaveBeenCalledWith(`/don-hang/${order.code}`));
        expect(screen.queryByRole("heading", { level: 1, name: /Theo dõi/ })).toBeNull();
        unmount();
        continue;
      }
      tracked += 1;
      const { container, unmount } = render(<TrackingPage code={order.code} />);
      await screen.findByRole("heading", { level: 1, name: new RegExp(order.code) }, LONG);
      const text = container.textContent ?? "";
      expect(text, order.code).not.toMatch(RAW_CODES);
      expect(text, order.code).not.toMatch(FORBIDDEN_FEATURES);
      const processed = order.statusHistory.some((h) => ["PROCESSING", "SHIPPED", "COMPLETED"].includes(h.status));
      expect(stepItems().length > 0, `${order.status} steps`).toBe(processed);
      expect(screen.queryByRole("region", { name: "Lịch sử cập nhật" }) !== null, `${order.status} history`).toBe(!processed);
      expect(screen.queryByRole("region", { name: "Thông tin vận chuyển" }) !== null, `${order.status} shipping`).toBe(order.status === "SHIPPED" || order.status === "COMPLETED" || (order.status === "PROCESSING" && !!(order.shipping?.carrier || order.shipping?.trackingCode)));
      for (const t of ["Trạng thái đơn hàng", "Trạng thái thanh toán"]) expect(region(t)).toBeInTheDocument();
      expect(screen.getByRole("link", { name: "Xem chi tiết đơn hàng" })).toBeInTheDocument();
      // times only from history; the unreached stage shows a dash
      if (order.status === "PROCESSING") expect(within(stepItems()[3]).getByText("—")).toBeInTheDocument();
      // staff-entered shipping data only
      if (order.status === "SHIPPED" && !order.shipping?.carrier) expect(text, order.code).not.toMatch(/Mã vận đơn|GHN|GHTK|VTP/);
      if (order.shipping?.trackingCode && order.status !== "PENDING_PAYMENT") expect(text).toContain(order.shipping.trackingCode);
      unmount();
    }
    expect(tracked).toBe(13);
  });
});
