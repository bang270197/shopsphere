import { render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { FIXTURE_NOW, ORDER_FIXTURES } from "@/lib/mock/order-fixtures";
import { FORBIDDEN_FEATURES, RAW_CODES } from "./orderTestKit";
import { OrderView } from "./OrderView";
import { StateGallery } from "./StateGallery";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

const article = (id: string) => document.querySelector<HTMLElement>(`[data-fixture="${id}"]`)!;

describe("StateGallery (all ten states from fixtures)", () => {
  it("renders every fixture under the ten numbered states", () => {
    render(<StateGallery />);
    expect([...document.querySelectorAll("section[id^=\"trang-thai-\"] > h2")].map((h) => h.textContent)).toEqual([
      "1. Đang kiểm tra tồn kho",
      "2. Chờ thanh toán",
      "3. Thanh toán thất bại",
      "4. Đơn hàng hết hạn",
      "5. Bị từ chối do không đủ tồn kho",
      "6. Đã xác nhận",
      "7. Đang xử lý",
      "8. Đang giao",
      "9. Hoàn thành",
      "10. Đã hủy",
    ]);
    expect(document.querySelectorAll("[data-fixture]")).toHaveLength(ORDER_FIXTURES.length);
    // both payment methods appear wherever both exist
    for (const state of ["checking-stock", "rejected", "confirmed", "processing", "shipped", "completed"] as const) {
      const methods = new Set(ORDER_FIXTURES.filter((f) => f.state === state).map((f) => f.order.payment.method));
      expect(methods.size, state).toBe(2);
    }
  });

  it("rule 1: every state has its own order-status card and payment-status card with their own headings", () => {
    render(<StateGallery />);
    for (const f of ORDER_FIXTURES) {
      const a = article(f.id);
      const orderCard = within(a).getByRole("heading", { name: "Trạng thái đơn hàng" }).closest("section")!;
      const paymentCard = within(a).getByRole("heading", { name: "Trạng thái thanh toán" }).closest("section")!;
      expect(orderCard, f.id).not.toBe(paymentCard);
      expect(orderCard.contains(paymentCard), f.id).toBe(false);
    }
  });

  it("no raw enum code and no review / return / complaint wording in any state", () => {
    const { container } = render(<StateGallery />);
    const text = container.textContent ?? "";
    expect(text).not.toMatch(RAW_CODES);
    expect(text).not.toMatch(FORBIDDEN_FEATURES);
    for (const el of screen.queryAllByRole("button")) expect(el.textContent).not.toMatch(FORBIDDEN_FEATURES);
    for (const el of screen.queryAllByRole("link")) expect(el.textContent).not.toMatch(FORBIDDEN_FEATURES);
  });

  it("rule 3: the delivery progress heading appears only in the processing, shipped, completed and staff-cancelled-after-processing fixtures", () => {
    render(<StateGallery />);
    const withProgress = ORDER_FIXTURES.filter((f) => within(article(f.id)).queryByRole("heading", { name: "Tiến trình giao hàng" })).map((f) => f.id);
    expect(withProgress).toEqual(["processing-cod", "processing-mock", "shipped-cod", "shipped-mock", "completed-cod", "completed-mock", "cancelled-staff-processing"]);
  });

  it("rule 2: a paid confirmed order and a pending/failed/expired one show no delivery wording", () => {
    render(<StateGallery />);
    for (const id of ["confirmed-mock", "confirmed-cod", "awaiting-mock", "failed-mock", "expired-mock", "rejected-mock", "cancelled-cod"]) {
      const text = article(id).textContent ?? "";
      expect(text, id).not.toMatch(/Đang giao hàng|Đơn hàng đang được giao|Tiến trình giao hàng|Giao hàng thành công/);
    }
  });

  it("a cancelled order that never reached processing shows 'Lịch sử cập nhật', never a delivery progress", () => {
    render(<StateGallery />);
    const a = article("cancelled-cod");
    expect(within(a).getByRole("heading", { name: "Lịch sử cập nhật" })).toBeInTheDocument();
    expect(within(a).queryByRole("heading", { name: "Tiến trình giao hàng" })).toBeNull();
    const staff = article("cancelled-staff-processing");
    expect(within(staff).queryByRole("heading", { name: "Lịch sử cập nhật" })).toBeNull();
    expect(within(staff).getAllByRole("listitem")).toHaveLength(2);
  });

  it("shipping info appears only where staff entered it; nothing is invented otherwise", () => {
    render(<StateGallery />);
    const withInfo = article("shipped-cod");
    expect(within(withInfo).getByText("Giao Hàng Nhanh")).toBeInTheDocument();
    expect(within(withInfo).getByText("GHN260612345")).toBeInTheDocument();
    expect(within(withInfo).getByText("14/12/2026")).toBeInTheDocument();
    const without = article("shipped-mock");
    expect(within(without).getByText(/Chưa có thông tin đơn vị vận chuyển/)).toBeInTheDocument();
    expect(within(without).queryByText("Mã vận đơn")).toBeNull();
    expect(within(without).queryByText("Đơn vị vận chuyển")).toBeNull();
  });

  it("state 2 and 3 show the hold as mm:ss; state 4 shows no countdown or pay button; late success is announced", () => {
    render(<StateGallery />);
    expect(within(article("awaiting-mock")).getByTestId("hold-countdown")).toHaveTextContent("10:00");
    expect(within(article("failed-mock")).getByTestId("hold-countdown")).toHaveTextContent("06:00");
    expect(within(article("failed-mock")).getByRole("link", { name: "Thanh toán lại" })).toBeInTheDocument();
    expect(within(article("awaiting-mock")).getByRole("link", { name: "Thanh toán ngay" })).toBeInTheDocument();
    const expired = article("expired-late-mock");
    expect(within(expired).queryByTestId("hold-countdown")).toBeNull();
    expect(within(expired).queryByRole("link", { name: /Thanh toán/ })).toBeNull();
    expect(within(expired).getByTestId("late-payment-notice")).toBeInTheDocument();
    expect(within(article("expired-mock")).getByText("Thanh toán hết hạn")).toBeInTheDocument();
  });

  it("state 5 gives the reason as a table (requested vs available) and links back to the cart", () => {
    render(<StateGallery />);
    const a = article("rejected-cod");
    const rows = within(a).getAllByTestId("shortage-row");
    expect(rows).toHaveLength(2);
    expect(within(rows[0]).getAllByRole("cell").map((c) => c.textContent)).toEqual(["3", "1"]);
    expect(within(a).getByRole("link", { name: "Quay lại giỏ hàng" })).toHaveAttribute("href", "/gio-hang");
    expect(within(a).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
  });

  it("COD stays 'Chờ thanh toán' in shipped and completed; Mock paid shows the success badge", () => {
    render(<StateGallery />);
    for (const id of ["shipped-cod", "completed-cod"]) {
      const card = within(article(id)).getByRole("heading", { name: "Trạng thái thanh toán" }).closest("section")!;
      expect(within(card).getByText("Chờ thanh toán"), id).toBeInTheDocument();
    }
    const paid = within(article("completed-mock")).getByRole("heading", { name: "Trạng thái thanh toán" }).closest("section")!;
    expect(within(paid).getByText("Thanh toán thành công")).toBeInTheDocument();
  });

  it("cancelled shows who, when and the reason; a paid one shows the refund state", () => {
    render(<StateGallery />);
    const a = article("cancelled-cod");
    expect(within(a).getByText("Bạn đã hủy đơn hàng lúc 12/12/2026 09:30.")).toBeInTheDocument();
    expect(within(a).getByText("Lý do: Đổi ý, không còn nhu cầu mua")).toBeInTheDocument();
    expect(within(a).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
    expect(within(article("cancelled-mock-refunded")).getAllByText("Đã hoàn tiền").length).toBeGreaterThan(0);
    expect(within(article("cancelled-staff-processing")).getByText("Cửa hàng đã hủy đơn hàng lúc 12/12/2026 09:45.")).toBeInTheDocument();
  });

  it("each banner is a named region with one headline in a polite live region", () => {
    render(<StateGallery />);
    const banners = screen.getAllByRole("region", { name: "Trạng thái hiện tại của đơn hàng" });
    expect(banners).toHaveLength(ORDER_FIXTURES.length);
    for (const b of banners) expect(b.querySelector('[aria-live="polite"] h3')).not.toBeNull();
  });
});

describe("OrderView with a fixture", () => {
  it("renders the page headline as the single h1 and takes the time from the caller", () => {
    const order = ORDER_FIXTURES.find((f) => f.id === "awaiting-mock")!.order;
    render(<OrderView order={order} nowMs={FIXTURE_NOW + 5 * 60_000} />);
    expect(screen.getAllByRole("heading", { level: 1 })).toHaveLength(1);
    expect(screen.getByTestId("hold-countdown")).toHaveTextContent("05:00");
  });
});
