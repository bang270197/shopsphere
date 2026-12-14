import { formatIsoDate } from "@/lib/format";
import { FULFILMENT_ADMIN } from "@/lib/labels/fulfilment";
import type { FulfilmentTab } from "@/lib/models/admin";
import type { Order } from "@/lib/models/order";

/** Pure display rules of the work board (ticket 0022): the waiting time, how urgent it reads, and the shipping rows staff typed. */

const MIN = 60_000;
const HOUR = 60 * MIN;
const DAY = 24 * HOUR;

/** "5 phút", "2 giờ 15 phút", "3 ngày 4 giờ": the two largest units, never rounded up; under a minute reads "Vừa xong". */
export function waitingText(sinceIso: string, nowMs: number): string {
  const ms = Math.max(0, nowMs - Date.parse(sinceIso));
  if (ms < MIN) return FULFILMENT_ADMIN.justNow;
  const days = Math.floor(ms / DAY);
  const hours = Math.floor((ms % DAY) / HOUR);
  const minutes = Math.floor((ms % HOUR) / MIN);
  if (days > 0) return hours > 0 ? `${days} ngày ${hours} giờ` : `${days} ngày`;
  if (ms >= HOUR) return minutes > 0 ? `${hours} giờ ${minutes} phút` : `${hours} giờ`;
  return `${minutes} phút`;
}

export type Urgency = "normal" | "late" | "overdue";

/** A working order waiting a day reads "late", two days "overdue"; a finished order is never urgent. The time itself is always written out. */
export function urgencyOf(tab: FulfilmentTab, sinceIso: string, nowMs: number): Urgency {
  if (tab === "recent") return "normal";
  const age = nowMs - Date.parse(sinceIso);
  return age >= 2 * DAY ? "overdue" : age >= DAY ? "late" : "normal";
}

/** Only what staff entered (carrier, tracking code, estimate); nothing is generated. */
export function shippingSummary(order: Pick<Order, "shipping">): { label: string; value: string }[] {
  const s = order.shipping;
  const rows: { label: string; value: string }[] = [];
  if (s?.carrier) rows.push({ label: FULFILMENT_ADMIN.card.carrier, value: s.carrier });
  if (s?.trackingCode) rows.push({ label: FULFILMENT_ADMIN.card.tracking, value: s.trackingCode });
  if (s?.estimatedDelivery) rows.push({ label: FULFILMENT_ADMIN.card.estimate, value: formatIsoDate(s.estimatedDelivery) });
  return rows;
}
