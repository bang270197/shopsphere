import Link from "next/link";
import { FULFILMENT_TABS } from "@/lib/api/fulfilmentBoard";
import { FULFILMENT_ADMIN } from "@/lib/labels/fulfilment";
import type { FulfilmentTab } from "@/lib/models/admin";
import { fulfilmentHref } from "./fulfilmentUrl";

const T = FULFILMENT_ADMIN;

/** The four steps as a row of tiles with live counts: the count is the figure staff scan first, the step number says where in the lifecycle it sits. */
export function FulfilmentTabs({ active, counts }: { active: FulfilmentTab; counts: Record<FulfilmentTab, number> | undefined }) {
  return (
    <nav aria-label={T.tabsLabel}>
      <ol className="grid grid-cols-2 gap-2 xl:grid-cols-4">
        {FULFILMENT_TABS.map((tab, index) => {
          const on = tab === active;
          const count = counts?.[tab];
          return (
            <li key={tab}>
              <Link
                href={fulfilmentHref(tab)}
                replace
                scroll={false}
                aria-current={on ? "page" : undefined}
                data-tab={tab}
                className={`flex min-h-[4.25rem] items-center gap-3 rounded-tile border-2 px-3.5 py-2.5 ${on ? "border-lagoon bg-lagoon-soft" : "border-line bg-shell hover:border-lagoon"}`}
              >
                <span aria-hidden="true" className={`grid size-7 shrink-0 place-items-center rounded-full text-xs font-bold ${on ? "bg-lagoon text-shell" : "bg-mist text-ink-soft"}`}>
                  {index + 1}
                </span>
                <span className="min-w-0 flex-1 text-sm font-semibold leading-tight">{T.tabs[tab]}</span>
                <span data-testid={`count-${tab}`} className={`font-display text-2xl font-bold tabular-nums ${on ? "text-lagoon-deep" : count === 0 ? "text-ink-soft/60" : "text-ink"}`}>
                  {count ?? "–"}
                </span>
              </Link>
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
