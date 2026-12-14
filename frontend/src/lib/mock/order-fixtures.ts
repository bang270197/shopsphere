import type { Order, OrderStatus, Payment, PaymentMethod, PricedLine, Refund, ShippingInfo, StockShortage } from "../models/order";

/**
 * Deterministic orders for the ten order states (ticket 0011): the dev-only state gallery, component tests
 * and screenshots all read these. They are plain stored orders as the adapter would return them, against a
 * fixed clock, so nothing here depends on the catalog, the address book or the wall clock.
 */

/** The fixed "now" every fixture is drawn against: 12/12/2026 10:05 in Vietnam. */
export const FIXTURE_NOW = Date.UTC(2026, 11, 12, 3, 5, 0);

export type FixtureState = "checking-stock" | "awaiting-payment" | "payment-failed" | "expired" | "rejected" | "confirmed" | "processing" | "shipped" | "completed" | "cancelled";

export interface OrderFixture {
  id: string;
  /** The state this order must map to (a test asserts it against the view model). */
  state: FixtureState;
  /** Short caption for the gallery. */
  caption: string;
  order: Order;
}

/** `at("09:45")` is today 09:45 Vietnam time; `at("14:20", -2)` is two days earlier. */
function at(hhmm: string, dayOffset = 0): string {
  const [h, m] = hhmm.split(":").map(Number);
  return new Date(Date.UTC(2026, 11, 12 + dayOffset, h - 7, m)).toISOString();
}

const LINES: PricedLine[] = [
  {
    productId: "fx-audio",
    sku: "AUR-0004",
    name: "Tai nghe không dây Aurora",
    options: { "Màu": "Xanh đêm" },
    thumbnail: { alt: "Tai nghe không dây Aurora", tone: "indigo", icon: "audio" },
    listPrice: 520000,
    unitPrice: 449000,
    salePriceApplied: 449000,
    quantity: 2,
    lineTotal: 898000,
  },
  {
    productId: "fx-kettle",
    variantSku: "LAV-0022-02",
    sku: "LAV-0022-02",
    name: "Ấm đun siêu tốc Lavie 1,7L",
    options: { "Màu": "Trắng ngà" },
    thumbnail: { alt: "Ấm đun siêu tốc Lavie 1,7L", tone: "teal", icon: "home" },
    listPrice: 339000,
    unitPrice: 339000,
    quantity: 1,
    lineTotal: 339000,
  },
];

const SUBTOTAL = 1237000;
const SHORTAGES: StockShortage[] = [
  { productId: "fx-audio", name: "Tai nghe không dây Aurora", requested: 3, available: 1 },
  { productId: "fx-kettle", variantSku: "LAV-0022-02", name: "Ấm đun siêu tốc Lavie 1,7L", requested: 1, available: 0 },
];

interface Spec {
  seq: number;
  method: PaymentMethod;
  status: OrderStatus;
  placedAt: string;
  history: [OrderStatus, string][];
  payment?: Partial<Payment>;
  shipping?: Partial<ShippingInfo>;
  refunds?: Refund[];
  extra?: Partial<Order>;
}

function build(spec: Spec): Order {
  const { method, status, placedAt } = spec;
  const payment: Payment = { method, status: "PENDING", amount: SUBTOTAL, attempts: [], ...spec.payment };
  return {
    code: `SS20261212${String(spec.seq).padStart(4, "0")}`,
    userId: "fixture-user",
    status,
    placedAt,
    updatedAt: spec.history[spec.history.length - 1][1],
    statusHistory: spec.history.map(([s, time]) => ({ status: s, at: time })),
    lines: LINES,
    subtotal: SUBTOTAL,
    shippingFee: 0,
    discount: 0,
    total: SUBTOTAL,
    currency: "VND",
    shippingAddress: {
      recipient: "Nguyễn Minh Anh",
      phone: "0901234567",
      label: "Nhà riêng",
      street: "12 Nguyễn Huệ",
      ward: "Phường Bến Nghé",
      district: "Quận 1",
      province: "TP. Hồ Chí Minh",
      fullAddress: "12 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh",
    },
    seal: "fixture",
    shipping: { method: "Giao hàng tiêu chuẩn", ...spec.shipping },
    payment,
    refunds: spec.refunds ?? [],
    reservation: "HELD",
    ...spec.extra,
  };
}

const PI = "PENDING_INVENTORY" as const;
const PP = "PENDING_PAYMENT" as const;

const fixtures: OrderFixture[] = [
  // 1. Đang kiểm tra tồn kho
  { id: "checking-cod", state: "checking-stock", caption: "COD, đang kiểm tra hàng", order: build({ seq: 1, method: "COD", status: PI, placedAt: at("10:04"), history: [[PI, at("10:04")]], extra: { reservation: "NONE", inventoryCheckAt: at("10:06") } }) },
  { id: "checking-mock", state: "checking-stock", caption: "Mock Payment, đang kiểm tra hàng", order: build({ seq: 2, method: "MOCK_PAYMENT", status: PI, placedAt: at("10:04"), history: [[PI, at("10:04")]], extra: { reservation: "NONE", inventoryCheckAt: at("10:06") } }) },
  // 2. Chờ thanh toán
  { id: "awaiting-mock", state: "awaiting-payment", caption: "Mock Payment, chưa thử thanh toán", order: build({ seq: 3, method: "MOCK_PAYMENT", status: PP, placedAt: at("10:00"), history: [[PI, at("10:00")], [PP, at("10:00")]], extra: { expiresAt: at("10:15") } }) },
  // 3. Thanh toán thất bại
  { id: "failed-mock", state: "payment-failed", caption: "Mock Payment, thanh toán thất bại, còn thời gian giữ hàng", order: build({ seq: 4, method: "MOCK_PAYMENT", status: PP, placedAt: at("09:56"), history: [[PI, at("09:56")], [PP, at("09:56")]], payment: { attempts: [{ at: at("10:02"), result: "FAILED" }] }, extra: { expiresAt: at("10:11") } }) },
  // 4. Đơn hàng hết hạn
  { id: "expired-mock", state: "expired", caption: "Mock Payment, hết thời gian giữ hàng", order: build({ seq: 5, method: "MOCK_PAYMENT", status: "EXPIRED", placedAt: at("09:30"), history: [[PI, at("09:30")], [PP, at("09:30")], ["EXPIRED", at("09:45")]], payment: { status: "EXPIRED" }, extra: { reservation: "RELEASED", expiredReason: "HOLD_LAPSED" } }) },
  { id: "expired-late-mock", state: "expired", caption: "Mock Payment, hết hạn rồi mới có giao dịch thành công (bị bỏ qua)", order: build({ seq: 6, method: "MOCK_PAYMENT", status: "EXPIRED", placedAt: at("09:30"), history: [[PI, at("09:30")], [PP, at("09:30")], ["EXPIRED", at("09:45")]], payment: { status: "EXPIRED", attempts: [{ at: at("09:50"), result: "LATE_IGNORED" }] }, extra: { reservation: "RELEASED", expiredReason: "HOLD_LAPSED" } }) },
  // 5. Bị từ chối do không đủ tồn kho
  { id: "rejected-cod", state: "rejected", caption: "COD, không đủ tồn kho", order: build({ seq: 7, method: "COD", status: "REJECTED_OUT_OF_STOCK", placedAt: at("10:00"), history: [[PI, at("10:00")], ["REJECTED_OUT_OF_STOCK", at("10:00")]], extra: { reservation: "NONE", shortages: SHORTAGES } }) },
  { id: "rejected-mock", state: "rejected", caption: "Mock Payment, không đủ tồn kho", order: build({ seq: 8, method: "MOCK_PAYMENT", status: "REJECTED_OUT_OF_STOCK", placedAt: at("10:00"), history: [[PI, at("10:00")], ["REJECTED_OUT_OF_STOCK", at("10:00")]], extra: { reservation: "NONE", shortages: SHORTAGES } }) },
  // 6. Đã xác nhận
  { id: "confirmed-cod", state: "confirmed", caption: "COD, đã xác nhận, thanh toán khi nhận hàng", order: build({ seq: 9, method: "COD", status: "CONFIRMED", placedAt: at("10:00"), history: [[PI, at("10:00")], ["CONFIRMED", at("10:00")]] }) },
  { id: "confirmed-mock", state: "confirmed", caption: "Mock Payment, đã thanh toán", order: build({ seq: 10, method: "MOCK_PAYMENT", status: "CONFIRMED", placedAt: at("09:58"), history: [[PI, at("09:58")], [PP, at("09:58")], ["CONFIRMED", at("10:01")]], payment: { status: "SUCCEEDED", paidAt: at("10:01"), attempts: [{ at: at("09:59"), result: "FAILED" }, { at: at("10:01"), result: "SUCCEEDED" }] } }) },
  // 7. Đang xử lý
  { id: "processing-cod", state: "processing", caption: "COD, đang xử lý", order: build({ seq: 11, method: "COD", status: "PROCESSING", placedAt: at("08:30"), history: [[PI, at("08:30")], ["CONFIRMED", at("08:30")], ["PROCESSING", at("09:40")]] }) },
  { id: "processing-mock", state: "processing", caption: "Mock Payment, đang xử lý", order: build({ seq: 12, method: "MOCK_PAYMENT", status: "PROCESSING", placedAt: at("08:30"), history: [[PI, at("08:30")], [PP, at("08:30")], ["CONFIRMED", at("08:34")], ["PROCESSING", at("09:40")]], payment: { status: "SUCCEEDED", paidAt: at("08:34") } }) },
  // 8. Đang giao
  { id: "shipped-cod", state: "shipped", caption: "COD, đang giao, có thông tin vận chuyển, chưa thu tiền", order: build({ seq: 13, method: "COD", status: "SHIPPED", placedAt: at("09:00", -1), history: [[PI, at("09:00", -1)], ["CONFIRMED", at("09:00", -1)], ["PROCESSING", at("14:20", -1)], ["SHIPPED", at("08:15")]], shipping: { carrier: "Giao Hàng Nhanh", trackingCode: "GHN260612345", estimatedDelivery: "2026-12-14" } }) },
  { id: "shipped-mock", state: "shipped", caption: "Mock Payment, đang giao, cửa hàng chưa nhập thông tin vận chuyển", order: build({ seq: 14, method: "MOCK_PAYMENT", status: "SHIPPED", placedAt: at("09:00", -1), history: [[PI, at("09:00", -1)], [PP, at("09:00", -1)], ["CONFIRMED", at("09:04", -1)], ["PROCESSING", at("14:20", -1)], ["SHIPPED", at("08:15")]], payment: { status: "SUCCEEDED", paidAt: at("09:04", -1) } }) },
  // 9. Hoàn thành
  { id: "completed-cod", state: "completed", caption: "COD, hoàn thành, cửa hàng chưa ghi nhận thu tiền", order: build({ seq: 15, method: "COD", status: "COMPLETED", placedAt: at("10:00", -4), history: [[PI, at("10:00", -4)], ["CONFIRMED", at("10:00", -4)], ["PROCESSING", at("09:10", -3)], ["SHIPPED", at("15:30", -3)], ["COMPLETED", at("11:05", -1)]], shipping: { carrier: "Viettel Post", trackingCode: "VTP778899", estimatedDelivery: "2026-12-11" }, extra: { reservation: "CONVERTED" } }) },
  { id: "completed-mock", state: "completed", caption: "Mock Payment, hoàn thành", order: build({ seq: 16, method: "MOCK_PAYMENT", status: "COMPLETED", placedAt: at("10:00", -4), history: [[PI, at("10:00", -4)], [PP, at("10:00", -4)], ["CONFIRMED", at("10:03", -4)], ["PROCESSING", at("09:10", -3)], ["SHIPPED", at("15:30", -3)], ["COMPLETED", at("11:05", -1)]], payment: { status: "SUCCEEDED", paidAt: at("10:03", -4) }, extra: { reservation: "CONVERTED" } }) },
  // 10. Đã hủy
  { id: "cancelled-cod", state: "cancelled", caption: "COD, khách hủy khi mới xác nhận (chưa xử lý)", order: build({ seq: 17, method: "COD", status: "CANCELLED", placedAt: at("09:00"), history: [[PI, at("09:00")], ["CONFIRMED", at("09:00")], ["CANCELLED", at("09:30")]], extra: { reservation: "RELEASED", cancelledBy: "customer", cancelledAt: at("09:30"), cancelReason: "Đổi ý, không còn nhu cầu mua" } }) },
  { id: "cancelled-mock-refunded", state: "cancelled", caption: "Mock Payment, khách hủy sau khi đã thanh toán (hoàn tiền)", order: build({ seq: 18, method: "MOCK_PAYMENT", status: "CANCELLED", placedAt: at("09:00"), history: [[PI, at("09:00")], [PP, at("09:00")], ["CONFIRMED", at("09:03")], ["CANCELLED", at("09:30")]], payment: { status: "REFUNDED", paidAt: at("09:03") }, refunds: [{ at: at("09:30"), amount: SUBTOTAL, reason: "Hủy đơn hàng" }], extra: { reservation: "RELEASED", cancelledBy: "customer", cancelledAt: at("09:30") } }) },
  { id: "cancelled-staff-processing", state: "cancelled", caption: "Cửa hàng hủy sau khi đã vào bước xử lý (chỉ hiện các bước đã đi qua)", order: build({ seq: 19, method: "MOCK_PAYMENT", status: "CANCELLED", placedAt: at("08:00"), history: [[PI, at("08:00")], [PP, at("08:00")], ["CONFIRMED", at("08:05")], ["PROCESSING", at("09:00")], ["CANCELLED", at("09:45")]], payment: { status: "REFUNDED", paidAt: at("08:05") }, refunds: [{ at: at("09:45"), amount: SUBTOTAL, reason: "Hủy đơn hàng" }], extra: { reservation: "RELEASED", cancelledBy: "staff", cancelledAt: at("09:45"), cancelReason: "Sản phẩm bị lỗi khi kiểm tra" } }) },
];

export const ORDER_FIXTURES: readonly OrderFixture[] = fixtures;

/** The Owner's ten states in catalogue order, with the heading the gallery uses. */
export const FIXTURE_STATES: readonly { state: FixtureState; number: number; title: string }[] = [
  { state: "checking-stock", number: 1, title: "Đang kiểm tra tồn kho" },
  { state: "awaiting-payment", number: 2, title: "Chờ thanh toán" },
  { state: "payment-failed", number: 3, title: "Thanh toán thất bại" },
  { state: "expired", number: 4, title: "Đơn hàng hết hạn" },
  { state: "rejected", number: 5, title: "Bị từ chối do không đủ tồn kho" },
  { state: "confirmed", number: 6, title: "Đã xác nhận" },
  { state: "processing", number: 7, title: "Đang xử lý" },
  { state: "shipped", number: 8, title: "Đang giao" },
  { state: "completed", number: 9, title: "Hoàn thành" },
  { state: "cancelled", number: 10, title: "Đã hủy" },
];
