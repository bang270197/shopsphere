import type { OrderStatus, PaymentMethod, PaymentStatus } from "../models/order";
import type { StockStatus } from "../stock";

/** Customer-facing Vietnamese stock labels; the raw status codes are never shown. */
export const STOCK_STATUS_LABEL: Record<StockStatus, string> = {
  IN_STOCK: "Còn hàng",
  LOW_STOCK: "Sắp hết hàng",
  OUT_OF_STOCK: "Hết hàng",
};

/** Shown when a quantity is held back by the units a customer can buy (available stock). */
export const stockLimitMessage = (available: number): string => `Chỉ còn ${available} sản phẩm`;

/** Customer-facing order status labels (Owner, 2026-12-12). The codes are technical references only. */
export const ORDER_STATUS_LABEL: Record<OrderStatus, string> = {
  PENDING_INVENTORY: "Đang kiểm tra tồn kho",
  PENDING_PAYMENT: "Chờ thanh toán",
  CONFIRMED: "Đã xác nhận",
  PROCESSING: "Đang xử lý",
  SHIPPED: "Đang giao hàng",
  COMPLETED: "Đã hoàn thành",
  CANCELLED: "Đã hủy",
  EXPIRED: "Đã hết hạn",
  REJECTED_OUT_OF_STOCK: "Bị từ chối do hết hàng",
};

/** Customer-facing payment status labels. A failed attempt is not a status (see `payment.attempts`). */
export const PAYMENT_STATUS_LABEL: Record<PaymentStatus, string> = {
  PENDING: "Chờ thanh toán",
  SUCCEEDED: "Thanh toán thành công",
  EXPIRED: "Thanh toán hết hạn",
  REFUNDED: "Đã hoàn tiền",
  PARTIALLY_REFUNDED: "Đã hoàn tiền một phần",
};

/** Shown instead of a payment badge when no payment ever took place on a cancelled or rejected order. */
export const NO_PAYMENT_LABEL = "Không phát sinh thanh toán";

export const PAYMENT_METHOD_LABEL: Record<PaymentMethod, string> = {
  COD: "Thanh toán khi nhận hàng (COD)",
  MOCK_PAYMENT: "Thanh toán trực tuyến mô phỏng (Mock Payment)",
};

export const ORDER_STATUS_HEADING = "Trạng thái đơn hàng";
export const PAYMENT_STATUS_HEADING = "Trạng thái thanh toán";

/** The four delivery stages (display only; they map onto CONFIRMED, PROCESSING, SHIPPED, COMPLETED). */
export const DELIVERY_STAGE_LABEL = {
  1: "Đơn hàng đã được xác nhận",
  2: "Đang chuẩn bị hàng",
  3: "Đang giao hàng",
  4: "Giao hàng thành công",
} as const;

/** One short sentence per delivery stage, shown on the tracking screen (ticket 0015). */
export const DELIVERY_STAGE_DESCRIPTION = {
  1: "Cửa hàng đã tiếp nhận và xác nhận đơn hàng của bạn.",
  2: "Cửa hàng đang kiểm tra, đóng gói sản phẩm.",
  3: "Đơn hàng đã được bàn giao cho đơn vị vận chuyển.",
  4: "Bạn đã nhận được hàng. Cảm ơn bạn đã mua sắm!",
} as const;

export const DELIVERY_STEP_STATE_LABEL = { done: "Đã hoàn thành", current: "Đang diễn ra", upcoming: "Chưa diễn ra" } as const;

/** Tracking screen copy (ticket 0015). */
export const TRACKING = {
  title: "Theo dõi đơn hàng",
  viewDetail: "Xem chi tiết đơn hàng",
  backToList: "Quay lại danh sách",
  noTime: "Chưa có thời gian cập nhật",
  copy: "Sao chép",
  copied: "Đã sao chép",
  copyFailed: "Không sao chép được",
  shippingEmpty: "Chưa có thông tin vận chuyển. Chúng tôi sẽ cập nhật ngay khi đơn vị vận chuyển tiếp nhận.",
  expiredNote: "Đơn hàng không còn hiệu lực nên không thể thanh toán lại.",
  expiredReason: "Hết thời gian giữ hàng mà chưa thanh toán",
  cancelledByCustomer: "Bạn đã hủy đơn hàng",
  cancelledByStaff: "Cửa hàng đã hủy đơn hàng",
  cancelledUnknown: "Đơn hàng đã được hủy",
  terminalState: "Đã kết thúc",
  stageChanged: "Đơn hàng đã chuyển sang bước",
  statusChanged: "Trạng thái đơn hàng đã cập nhật",
} as const;

/** The only actions an order screen may offer (Owner, 2026-12-12): no review, return, complaint or reorder. */
export const ORDER_ACTION_LABEL = {
  payNow: "Thanh toán ngay",
  payAgain: "Thanh toán lại",
  cancel: "Hủy đơn hàng",
  track: "Theo dõi đơn hàng",
  backToCart: "Quay lại giỏ hàng",
  backToOrders: "Quay lại danh sách đơn hàng",
  continueShopping: "Tiếp tục mua sắm",
} as const;

export const SHIPPING_INFO_HEADING = "Thông tin vận chuyển";
export const STATUS_HISTORY_HEADING = "Lịch sử cập nhật";
export const DELIVERY_PROGRESS_HEADING = "Tiến trình giao hàng";

/** Shorter payment-method wording for the order list cards (ticket 0013). */
export const PAYMENT_METHOD_LIST_LABEL: Record<PaymentMethod, string> = {
  COD: "Thanh toán khi nhận hàng (COD)",
  MOCK_PAYMENT: "Thanh toán trực tuyến (mô phỏng)",
};
