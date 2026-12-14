import { FULFILMENT_ADMIN } from "@/lib/labels/fulfilment";
import type { Order } from "@/lib/models/order";
import type { Staff } from "@/lib/models/staff";
import { can } from "@/lib/permissions";

/**
 * Which buttons the work board offers on an order (ticket 0022), one pure function over the order and the staff member, the same
 * pattern as `adminOrderActions`. Not-allowed actions are absent, never disabled. The adapter re-validates every step
 * (`ILLEGAL_TRANSITION` when the order moved on, `FORBIDDEN`). One action per state, plus editing the shipping information while shipped.
 */

export type FulfilmentActionId = "start" | "handover" | "complete" | "edit-shipping";

export interface FulfilmentAction {
  id: FulfilmentActionId;
  label: string;
  emphasis: "primary" | "quiet";
}

const T = FULFILMENT_ADMIN.actions;

export function fulfilmentActions(order: Pick<Order, "status">, staff: Pick<Staff, "active" | "permissions"> | null | undefined): FulfilmentAction[] {
  if (!can(staff, "fulfilment.manage")) return [];
  switch (order.status) {
    case "CONFIRMED":
      return [{ id: "start", label: T.start, emphasis: "primary" }];
    case "PROCESSING":
      return [{ id: "handover", label: T.handover, emphasis: "primary" }];
    case "SHIPPED":
      return [
        { id: "complete", label: T.complete, emphasis: "primary" },
        { id: "edit-shipping", label: T.editShipping, emphasis: "quiet" },
      ];
    default:
      return [];
  }
}
