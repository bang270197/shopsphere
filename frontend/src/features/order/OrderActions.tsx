import Link from "next/link";
import { useId } from "react";
import type { OrderAction } from "./orderStateViewModel";

const BASE = "inline-flex min-h-11 w-full items-center justify-center gap-1.5 rounded-tile px-5 text-center text-sm font-semibold";
const STYLE: Record<OrderAction["id"], string> = {
  pay: "bg-lagoon text-shell hover:bg-lagoon-deep",
  track: "border-2 border-lagoon bg-shell text-lagoon hover:bg-lagoon-soft",
  cancel: "border-2 border-sale/40 bg-shell text-sale-deep hover:bg-sale-soft",
  "back-to-cart": "bg-lagoon text-shell hover:bg-lagoon-deep",
  "back-to-orders": "min-h-10 text-lagoon underline-offset-4 hover:underline",
  "continue-shopping": "min-h-10 text-lagoon underline-offset-4 hover:underline",
};

/**
 * Group 5: only the actions the business rules allow right now (the view model's `availableActions`). A disallowed
 * action is absent, never disabled. The cancel action opens the confirmation; the rest are links.
 */
export function OrderActions({ actions, onCancel }: { actions: OrderAction[]; onCancel: () => void }) {
  const id = useId();
  return (
    <section aria-labelledby={id} data-testid="order-actions" className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <h2 id={id} className="font-display text-base font-semibold">
        Thao tác
      </h2>
      <div className="mt-3 flex flex-col gap-2.5">
        {actions.map((action) =>
          action.kind === "link" && action.href ? (
            <Link key={action.id} href={action.href} className={`${BASE} ${STYLE[action.id]}`}>
              {action.id === "back-to-orders" && <span aria-hidden="true">←</span>}
              {action.label}
            </Link>
          ) : (
            <button key={action.id} type="button" onClick={onCancel} className={`${BASE} ${STYLE[action.id]}`}>
              {action.label}
            </button>
          ),
        )}
      </div>
    </section>
  );
}
