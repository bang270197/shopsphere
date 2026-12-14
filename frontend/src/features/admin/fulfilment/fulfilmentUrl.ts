import { FULFILMENT_TABS, TAB_STATUS } from "@/lib/api/fulfilmentBoard";
import type { FulfilmentTab } from "@/lib/models/admin";
import type { OrderStatus } from "@/lib/models/order";

/** The work board keeps its tab in the URL (ticket 0022): shareable, survives a reload, and the order page and dashboard link into it. */

export const FULFILMENT_PATH = "/admin/xu-ly-giao-hang";

/** `tab` values (Vietnamese, shareable). */
export const TAB_PARAM: Record<FulfilmentTab, string> = { prepare: "can-chuan-bi", processing: "dang-chuan-bi", shipping: "dang-giao", recent: "hoan-thanh" };

export const DEFAULT_TAB: FulfilmentTab = "prepare";

type Raw = Pick<URLSearchParams, "get">;

export function parseFulfilmentTab(params: Raw): FulfilmentTab {
  const raw = params.get("tab");
  return FULFILMENT_TABS.find((tab) => TAB_PARAM[tab] === raw) ?? DEFAULT_TAB;
}

export function fulfilmentHref(tab: FulfilmentTab = DEFAULT_TAB): string {
  return tab === DEFAULT_TAB ? FULFILMENT_PATH : `${FULFILMENT_PATH}?tab=${TAB_PARAM[tab]}`;
}

/** The tab an order of this status is worked in, or `undefined` for a status the board does not work on. */
export function tabForStatus(status: OrderStatus): FulfilmentTab | undefined {
  return FULFILMENT_TABS.find((tab) => TAB_STATUS[tab] === status);
}
