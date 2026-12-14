import { ORDER_ADMIN } from "@/lib/labels/admin";
import type { Order, OrderStatus } from "@/lib/models/order";
import type { Staff } from "@/lib/models/staff";
import { can } from "@/lib/permissions";
import { FULFILMENT_PATH, fulfilmentHref, tabForStatus } from "../fulfilment/fulfilmentUrl";

/**
 * Which buttons the admin order page offers (ticket 0021), as one pure function over the order and the staff member.
 * Not-allowed actions are absent, never disabled. The adapter re-validates every one (`ILLEGAL_TRANSITION`, `FORBIDDEN`).
 * Fulfilment itself (prepare, hand over, deliver) is ticket 0022: here it is a link to that screen, on the tab the order is worked in.
 */

export type AdminOrderActionId = "start-processing" | "cancel" | "to-fulfilment";

export interface AdminOrderAction {
  id: AdminOrderActionId;
  label: string;
  kind: "button" | "link";
  href?: string;
  emphasis: "primary" | "danger" | "quiet";
}

/** Where staff may cancel: before the order is handed over, never on a terminal order. */
export const STAFF_CANCELLABLE: readonly OrderStatus[] = ["PENDING_PAYMENT", "CONFIRMED", "PROCESSING"];
/** The statuses the fulfilment screen (0022) acts on (the "done" list is a log: no link from there). */
const FULFILMENT_STATUSES: readonly OrderStatus[] = ["CONFIRMED", "PROCESSING", "SHIPPED"];

export { FULFILMENT_PATH };

export function adminOrderActions(order: Pick<Order, "status">, staff: Pick<Staff, "active" | "permissions"> | null | undefined): AdminOrderAction[] {
  const actions: AdminOrderAction[] = [];
  if (can(staff, "orders.manage")) {
    if (order.status === "CONFIRMED") actions.push({ id: "start-processing", label: ORDER_ADMIN.actions.startProcessing, kind: "button", emphasis: "primary" });
    if (STAFF_CANCELLABLE.includes(order.status)) actions.push({ id: "cancel", label: ORDER_ADMIN.actions.cancel, kind: "button", emphasis: "danger" });
  }
  if (can(staff, "fulfilment.manage") && FULFILMENT_STATUSES.includes(order.status)) {
    actions.push({ id: "to-fulfilment", label: ORDER_ADMIN.actions.toFulfilment, kind: "link", href: fulfilmentHref(tabForStatus(order.status)), emphasis: "quiet" });
  }
  return actions;
}
