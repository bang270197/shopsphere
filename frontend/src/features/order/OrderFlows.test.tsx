import { act, fireEvent, render, renderHook, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { advanceOrder, cancelOrder, getOrder, listAddresses, placeOrder, reportPaymentResult } from "@/lib/api";
import { HOLD_DURATION_MS, INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { T0, setup, teardown, type Fixture } from "@/lib/api/testkit";
import type { OrderLineInput, PaymentMethod } from "@/lib/models/order";
import { OrderPage } from "./OrderPage";
import { generalStatus } from "./orderTestKit";
import { useHoldCountdown } from "./useHoldCountdown";

const router = { push: vi.fn(), replace: vi.fn() };
vi.mock("next/navigation", () => ({ useRouter: () => router, useSearchParams: () => new URLSearchParams() }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
vi.mock("next/image", () => ({ default: () => null }));

const BIG: OrderLineInput[] = [{ productId: "p004", quantity: 2 }];
const FEW: OrderLineInput[] = [{ productId: "p010", quantity: 3 }];
const LONG = { timeout: 4000 };

let fx: Fixture;
beforeEach(async () => {
  vi.clearAllMocks();
  fx = await setup();
});
afterEach(() => {
  vi.useRealTimers();
  teardown();
});

async function place(method: PaymentMethod, lines = BIG) {
  const [address] = await listAddresses();
  return placeOrder({ lines, addressId: address.id, paymentMethod: method });
}
/** A Mock Payment order that finished its stock check and now waits for payment. */
async function awaiting() {
  const o = await place("MOCK_PAYMENT");
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return o;
}
const heading = (name: string | RegExp) => screen.findByRole("heading", { name }, LONG);
const card = (name: string) => screen.getByRole("heading", { name }).closest("section")!;

describe("useHoldCountdown (fake timers)", () => {
  it("follows the adapter clock, and calls onElapsed exactly once when the hold reaches zero", async () => {
    vi.useFakeTimers();
    const onElapsed = vi.fn();
    const { result } = renderHook(() => useHoldCountdown(new Date(T0 + 3000).toISOString(), onElapsed));
    expect(result.current.remainingMs).toBe(3000);
    fx.advance(1000);
    act(() => void vi.advanceTimersByTime(1000));
    expect(result.current.remainingMs).toBe(2000);
    expect(onElapsed).not.toHaveBeenCalled();
    fx.advance(2000);
    act(() => void vi.advanceTimersByTime(1000));
    expect(result.current.remainingMs).toBe(0);
    expect(onElapsed).toHaveBeenCalledTimes(1);
    fx.advance(5000);
    act(() => void vi.advanceTimersByTime(3000));
    expect(onElapsed).toHaveBeenCalledTimes(1);
  });

  it("has nothing to count when there is no hold", () => {
    vi.useFakeTimers();
    const onElapsed = vi.fn();
    const { result } = renderHook(() => useHoldCountdown(undefined, onElapsed));
    expect(result.current.remainingMs).toBeNull();
    act(() => void vi.advanceTimersByTime(5000));
    expect(onElapsed).not.toHaveBeenCalled();
  });
});

describe("Mock Payment: failure, retry within the hold, then success", () => {
  it("state 2, then state 3 with the minutes still held and a retry action, then confirmed", async () => {
    const o = await awaiting();
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đang chờ thanh toán");
    expect(screen.getByTestId("hold-countdown")).toHaveTextContent("14:59");
    expect(screen.getByRole("link", { name: "Thanh toán ngay" })).toHaveAttribute("href", `/thanh-toan/cong-thanh-toan/${o.code}`);
    expect(screen.getByRole("button", { name: "Hủy đơn hàng" })).toBeInTheDocument();

    await reportPaymentResult(o.code, "failure");
    await heading("Thanh toán không thành công");
    expect(screen.getByText("Đơn hàng vẫn được giữ trong 15 phút, bạn có thể thanh toán lại.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Thanh toán lại" })).toBeInTheDocument();
    expect(within(card("Thông tin thanh toán")).getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(within(card("Thông tin thanh toán")).getByText(/Lần thanh toán gần nhất không thành công lúc 12\/12\/2026 10:00/)).toBeInTheDocument();
    expect(within(generalStatus("Trạng thái đơn hàng")).getByText("Chờ thanh toán")).toBeInTheDocument();

    await reportPaymentResult(o.code, "success");
    await heading("Đặt hàng thành công");
    expect(screen.getByText("Thanh toán thành công — cảm ơn bạn")).toBeInTheDocument();
    expect(screen.queryByTestId("hold-countdown")).toBeNull();
    expect(screen.queryByRole("link", { name: /Thanh toán/ })).toBeNull();
    expect(screen.queryByRole("heading", { name: "Tiến trình giao hàng" })).toBeNull();
  });
});

describe("Mock Payment: failure then expiry; expiry then a late success", () => {
  it("the page flips to the expired state by itself when the hold reaches zero, with no pay button and the payment badge kept", async () => {
    const o = await awaiting();
    await reportPaymentResult(o.code, "failure");
    render(<OrderPage code={o.code} />);
    await heading("Thanh toán không thành công");
    fx.advance(HOLD_DURATION_MS);
    await heading("Đơn hàng đã hết hạn");
    expect(screen.getByText("Thanh toán đã hết hạn. Hàng đã được nhả về kho.")).toBeInTheDocument();
    expect(screen.queryByTestId("hold-countdown")).toBeNull();
    expect(screen.queryByRole("link", { name: /Thanh toán/ })).toBeNull();
    expect(within(card("Thông tin thanh toán")).getByText("Thanh toán hết hạn")).toBeInTheDocument();
    expect(within(generalStatus("Trạng thái đơn hàng")).getByText("Đã hết hạn")).toBeInTheDocument();
  });

  it("a success arriving after expiry is ignored: still expired, announced as ignored and refunded (simulated)", async () => {
    const o = await awaiting();
    fx.advance(HOLD_DURATION_MS);
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đã hết hạn");
    expect(screen.queryByTestId("late-payment-notice")).toBeNull();
    await reportPaymentResult(o.code, "success");
    await waitFor(() => expect(screen.getByTestId("late-payment-notice")).toHaveTextContent(/không được ghi nhận/));
    expect(screen.getByRole("heading", { name: "Đơn hàng đã hết hạn" })).toBeInTheDocument();
    expect(within(card("Thông tin thanh toán")).getByText("Thanh toán hết hạn")).toBeInTheDocument();
    const stored = await getOrder(o.code);
    expect(stored).toMatchObject({ status: "EXPIRED", payment: { status: "EXPIRED" } });
    expect(stored.payment.attempts.map((a) => a.result)).toEqual(["LATE_IGNORED"]);
  });
});

describe("shortage: the stock check rejects the order", () => {
  it("state 5 with a table of requested vs available per line, back to the cart, and no payment", async () => {
    await place("COD", FEW);
    const second = await place("COD", FEW);
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<OrderPage code={second.code} />);
    await heading("Không thể đặt hàng do không đủ tồn kho");
    const row = screen.getByTestId("shortage-row");
    expect(within(row).getAllByRole("cell").map((c) => c.textContent)).toEqual(["3", "1"]);
    expect(screen.getByRole("link", { name: "Quay lại giỏ hàng" })).toHaveAttribute("href", "/gio-hang");
    expect(within(card("Thông tin thanh toán")).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Tiến trình giao hàng" })).toBeNull();
  });
});

describe("cancelling from the banner", () => {
  it("asks first, then shows the cancelled state with who and when", async () => {
    const o = await place("COD");
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    fireEvent.click(screen.getByRole("button", { name: "Hủy đơn hàng" }));
    const dialog = await screen.findByRole("dialog", { name: "Hủy đơn hàng này?" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Giữ đơn hàng" }));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect((await getOrder(o.code)).status).toBe("CONFIRMED");

    fireEvent.click(screen.getByRole("button", { name: "Hủy đơn hàng" }));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Hủy đơn hàng" }));
    await heading("Đơn hàng đã hủy");
    expect(screen.getByText(/Bạn đã hủy đơn hàng lúc/)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Lịch sử cập nhật" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Tiến trình giao hàng" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Hủy đơn hàng" })).toBeNull();
    expect(within(card("Thông tin thanh toán")).getByText("Không phát sinh thanh toán")).toBeInTheDocument();
  });

  it("explains the refusal when staff moved the order on while the dialog was open", async () => {
    const o = await place("COD");
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    fireEvent.click(screen.getByRole("button", { name: "Hủy đơn hàng" }));
    const dialog = await screen.findByRole("dialog");
    await advanceOrder(o.code, "PROCESSING");
    fireEvent.click(within(dialog).getByRole("button", { name: "Hủy đơn hàng" }));
    expect(await within(dialog).findByRole("alert")).toHaveTextContent("Đơn hàng đã chuyển sang bước xử lý nên không thể hủy.");
    await heading("Đơn hàng đang được xử lý");
    expect((await getOrder(o.code)).status).toBe("PROCESSING");
  });

  it("cancelling a paid Mock Payment order shows the refund state", async () => {
    const o = await awaiting();
    await reportPaymentResult(o.code, "success");
    await cancelOrder(o.code, "Đổi ý");
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đã hủy");
    expect(screen.getByText("Lý do: Đổi ý")).toBeInTheDocument();
    expect(within(card("Thông tin thanh toán")).getByText("Đã hoàn tiền")).toBeInTheDocument();
    expect(within(card("Thông tin thanh toán")).getByTestId("refund-total")).toHaveTextContent("898.000₫");
  });
});
