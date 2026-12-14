import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { PRODUCTS } from "@/lib/mock/catalog-data";
import { getOrder, listAddresses, placeOrder, reportPaymentResult } from "@/lib/api";
import { onHandUnits } from "@/lib/api/inventory";
import { readDb } from "@/lib/api/mockDb";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import type { Product } from "@/lib/models/catalog";
import type { OrderLineInput, PaymentMethod } from "@/lib/models/order";
import { OrderPage } from "./OrderPage";
import { SimulationPanel } from "./SimulationPanel";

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

const kettle = PRODUCTS.find((p) => p.id === "p010") as Product; // 4 on hand
const ONE: OrderLineInput[] = [{ productId: "p010", quantity: 1 }];
const LONG = { timeout: 4000 };

let fx: Fixture;
beforeEach(async () => {
  vi.clearAllMocks();
  fx = await setup();
});
afterEach(() => {
  vi.unstubAllEnvs();
  teardown();
});

async function placed(method: PaymentMethod, lines = ONE) {
  const [address] = await listAddresses();
  const o = await placeOrder({ lines, addressId: address.id, paymentMethod: method });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  return getOrder(o.code);
}
const heading = (name: string | RegExp) => screen.findByRole("heading", { name }, LONG);
const click = (name: string | RegExp) => fireEvent.click(screen.getByRole("button", { name }));
const paymentCard = () => screen.getByRole("heading", { name: "Thông tin thanh toán" }).closest("section")!;

describe("SimulationPanel visibility", () => {
  it("is collapsed and labelled 'chỉ dùng khi thử nghiệm' against the mock adapter", async () => {
    const o = await placed("COD");
    render(<SimulationPanel order={o} />);
    const panel = screen.getByTestId("simulation-panel");
    expect(panel.tagName).toBe("DETAILS");
    expect(panel).not.toHaveAttribute("open");
    expect(within(panel).getByText("Công cụ mô phỏng")).toBeInTheDocument();
    expect(within(panel).getByText("(chỉ dùng khi thử nghiệm)")).toBeInTheDocument();
  });

  it("renders nothing when the adapter is the real API", async () => {
    const o = await placed("COD");
    vi.stubEnv("NEXT_PUBLIC_API_ADAPTER", "real");
    const { container } = render(<SimulationPanel order={o} />);
    expect(container).toBeEmptyDOMElement();
  });

  it("renders nothing in a production build", async () => {
    const o = await placed("COD");
    vi.stubEnv("NODE_ENV", "production");
    const { container } = render(<SimulationPanel order={o} />);
    expect(container).toBeEmptyDOMElement();
  });
});

describe("SimulationPanel actions on the order page", () => {
  it("'Tua nhanh 15 phút' lapses the hold and the page flips to expired", async () => {
    const o = await placed("MOCK_PAYMENT");
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đang chờ thanh toán");
    click("Tua nhanh 15 phút");
    await heading("Đơn hàng đã hết hạn");
    expect(screen.queryByTestId("hold-countdown")).toBeNull();
    expect(screen.getByText(/Đã thực hiện: tua nhanh 15 phút/)).toBeInTheDocument();
  });

  it("'Gửi giao dịch thành công đến muộn' is offered only after expiry and changes nothing but the late notice", async () => {
    const o = await placed("MOCK_PAYMENT");
    render(<OrderPage code={o.code} />);
    await heading("Đơn hàng đang chờ thanh toán");
    expect(screen.queryByRole("button", { name: "Gửi giao dịch thành công đến muộn" })).toBeNull();
    click("Tua nhanh 15 phút");
    await heading("Đơn hàng đã hết hạn");
    click("Gửi giao dịch thành công đến muộn");
    await waitFor(() => expect(screen.getByTestId("late-payment-notice")).toBeInTheDocument());
    expect(screen.getByRole("heading", { name: "Đơn hàng đã hết hạn" })).toBeInTheDocument();
    expect(within(paymentCard()).getByText("Thanh toán hết hạn")).toBeInTheDocument();
  });

  it("staff move a COD order through processing and shipping to completion; on-hand drops only at SHIPPED", async () => {
    const o = await placed("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(onHandUnits(readDb(), kettle)).toBe(4);

    click("Chuyển sang Đang xử lý");
    await heading("Đơn hàng đang được xử lý");
    expect(onHandUnits(readDb(), kettle)).toBe(4);
    expect(screen.queryByRole("button", { name: "Chuyển sang Đang xử lý" })).toBeNull();

    fireEvent.change(screen.getByLabelText(/Đơn vị vận chuyển/), { target: { value: "Giao Hàng Nhanh" } });
    fireEvent.change(screen.getByLabelText(/Mã vận đơn/), { target: { value: "GHN123456" } });
    fireEvent.change(screen.getByLabelText(/Ngày giao dự kiến/), { target: { value: "2026-12-15" } });
    click("Chuyển sang Đang giao hàng");
    await heading("Đơn hàng đang được giao");
    expect(onHandUnits(readDb(), kettle)).toBe(3);
    expect(screen.getByText("GHN123456")).toBeInTheDocument();
    expect(screen.getByText("15/12/2026")).toBeInTheDocument();
    expect(within(paymentCard()).getByText("Chờ thanh toán")).toBeInTheDocument();

    click("Chuyển sang Đã hoàn thành");
    await heading("Đơn hàng đã hoàn thành");
    expect(onHandUnits(readDb(), kettle)).toBe(3);
    expect(within(paymentCard()).getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(screen.getByText("Cửa hàng chưa ghi nhận khoản thu tiền khi nhận hàng.")).toBeInTheDocument();

    click("Xác nhận đã thu tiền COD");
    await waitFor(() => expect(within(paymentCard()).getByText("Thanh toán thành công")).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Xác nhận đã thu tiền COD" })).toBeNull();
  });

  it("shipping with every field empty stores nothing and shows no invented carrier or code", async () => {
    const o = await placed("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    click("Chuyển sang Đang xử lý");
    await heading("Đơn hàng đang được xử lý");
    click("Chuyển sang Đang giao hàng");
    await heading("Đơn hàng đang được giao");
    expect(screen.getByText(/Cửa hàng chưa cập nhật thông tin đơn vị vận chuyển/)).toBeInTheDocument();
    expect(screen.queryByText("Mã vận đơn")).toBeNull();
    expect((await getOrder(o.code)).shipping).toEqual({ method: "Giao hàng tiêu chuẩn" });
  });

  it("staff can cancel with a reason; the cancelled state names the shop and the reason, with the steps reached", async () => {
    const o = await placed("COD");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    click("Chuyển sang Đang xử lý");
    await heading("Đơn hàng đang được xử lý");
    fireEvent.change(screen.getByLabelText(/Lý do hủy/), { target: { value: "Sản phẩm bị lỗi" } });
    click("Cửa hàng hủy đơn");
    await heading("Đơn hàng đã hủy");
    expect(screen.getByText(/Cửa hàng đã hủy đơn hàng lúc/)).toBeInTheDocument();
    expect(screen.getByText("Lý do: Sản phẩm bị lỗi")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Tiến trình giao hàng" })).toBeInTheDocument();
    expect(screen.getAllByRole("listitem").filter((li) => li.hasAttribute("data-step-state"))).toHaveLength(2);
  });

  it("refunds a paid order in part, then in full", async () => {
    const o = await placed("MOCK_PAYMENT");
    await reportPaymentResult(o.code, "success");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    fireEvent.change(screen.getByLabelText(/Số tiền hoàn một phần/), { target: { value: "100000" } });
    click("Hoàn tiền một phần");
    await waitFor(() => expect(within(paymentCard()).getByText("Đã hoàn tiền một phần")).toBeInTheDocument());
    expect(within(paymentCard()).getByTestId("refund-total")).toHaveTextContent("100.000₫");
    click("Hoàn tiền toàn bộ");
    await waitFor(() => expect(within(paymentCard()).getByText("Đã hoàn tiền")).toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Hoàn tiền toàn bộ" })).toBeNull();
  });

  it("is absent from the order page against the real API", async () => {
    const o = await placed("COD");
    vi.stubEnv("NEXT_PUBLIC_API_ADAPTER", "real");
    render(<OrderPage code={o.code} />);
    await heading("Đặt hàng thành công");
    expect(screen.queryByTestId("simulation-panel")).toBeNull();
    expect(screen.queryByText("Công cụ mô phỏng")).toBeNull();
  });
});
