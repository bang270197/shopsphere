import { screen, within } from "@testing-library/react";

/** Shared by the order-screen tests. */

/** The status badge in the detail page's general-information group, by its label ("Trạng thái đơn hàng" or "Trạng thái thanh toán"). */
export function generalStatus(label: "Trạng thái đơn hàng" | "Trạng thái thanh toán"): HTMLElement {
  const general = screen.getByRole("region", { name: "Thông tin chung" });
  const term = within(general).getByText(label);
  return term.nextElementSibling as HTMLElement;
}

/** Every technical code the Owner defined: none may ever reach customer text. */
export const RAW_CODES =
  /\b(PENDING_INVENTORY|PENDING_PAYMENT|CONFIRMED|PROCESSING|SHIPPED|COMPLETED|CANCELLED|EXPIRED|REJECTED_OUT_OF_STOCK|PENDING|SUCCEEDED|REFUNDED|PARTIALLY_REFUNDED|MOCK_PAYMENT|FAILED|LATE_IGNORED|HOLD_LAPSED|IN_STOCK|LOW_STOCK|OUT_OF_STOCK)\b/;

/** Words the Owner kept out of the MVP: no review, return/exchange or complaint, and no reorder shortcut. */
export const FORBIDDEN_FEATURES = /đánh giá|nhận xét|đổi trả|đổi hàng|trả hàng|hoàn trả|khiếu nại|đặt lại|điều chỉnh theo tồn kho|chuyển sang cod/i;
