"use client";

import Link from "next/link";
import { useEffect, useRef } from "react";
import type { OrderTabCounts } from "@/lib/models/order";
import { ORDER_TABS, buildOrderListHref, tabLabel, type OrderListState, type OrderTab } from "./orderListUrl";

function countFor(tab: OrderTab, counts: OrderTabCounts | undefined): number | undefined {
  if (!counts) return undefined;
  return tab === "all" ? counts.all : counts.byStatus[tab];
}

/**
 * The seven tabs as links (`aria-current="page"` on the selected one). A tab is only a grouping of one existing status
 * (Tất cả = every status), so the three statuses with no tab appear under Tất cả. A horizontally scrollable row on phones.
 */
export function OrderListTabs({ state, counts }: { state: OrderListState; counts: OrderTabCounts | undefined }) {
  const current = useRef<HTMLAnchorElement>(null);
  useEffect(() => {
    current.current?.scrollIntoView?.({ inline: "center", block: "nearest" });
  }, [state.tab]);
  return (
    <nav aria-label="Nhóm đơn hàng" className="-mx-3 md:mx-0">
      <ul className="no-scrollbar flex gap-1 overflow-x-auto border-b border-line px-3 md:px-0">
        {ORDER_TABS.map((tab) => {
          const active = state.tab === tab;
          const count = countFor(tab, counts);
          const label = tabLabel(tab);
          return (
            <li key={tab} className="shrink-0">
              <Link
                ref={active ? current : undefined}
                href={buildOrderListHref(state, { tab })}
                scroll={false}
                aria-current={active ? "page" : undefined}
                aria-label={count === undefined ? label : `${label}, ${count} đơn hàng`}
                className={`-mb-px flex min-h-11 items-center gap-2 whitespace-nowrap border-b-4 px-3 text-sm ${active ? "border-lagoon font-bold text-lagoon-deep" : "border-transparent font-medium text-ink-soft hover:text-ink"}`}
              >
                {label}
                {count !== undefined && (
                  <span aria-hidden="true" className={`min-w-6 rounded-full px-1.5 text-center text-xs font-semibold leading-5 ${active ? "bg-lagoon text-shell" : "bg-line text-ink"}`}>
                    {count}
                  </span>
                )}
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
