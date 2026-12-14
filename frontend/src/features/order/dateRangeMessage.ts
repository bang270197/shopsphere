import { isIsoDate } from "@/lib/api/orderList";

export const INVERTED_RANGE_MESSAGE = "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.";

/**
 * Why a placed-date range cannot be applied, in plain Vietnamese, or `null` when it can. Open-ended ranges are fine; a
 * same-day range is fine; a start after the end is not.
 */
export function assertDateRangeMessage(from: string | undefined, to: string | undefined): string | null {
  if ((from !== undefined && !isIsoDate(from)) || (to !== undefined && !isIsoDate(to))) return "Ngày không hợp lệ.";
  if (from !== undefined && to !== undefined && from > to) return INVERTED_RANGE_MESSAGE;
  return null;
}
