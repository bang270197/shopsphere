"use client";

import { countItems } from "./cartStore";
import { useCart } from "./useCart";

/**
 * Item-count badge for the header cart icon: total quantity of valid lines (unavailable lines do
 * not count). Reads 0 on the server and before hydration; until the catalog has answered it shows
 * the stored quantity so the number does not jump from 0.
 */
export function CartBadge({ className = "" }: { className?: string }) {
  const { status, stored, summary } = useCart();
  const count = status === "ready" ? summary.itemCount : countItems(stored);
  return (
    <span
      aria-label={`${count} sản phẩm trong giỏ`}
      className={`grid min-w-5 place-items-center rounded-full bg-sale px-1 text-xs font-semibold leading-5 text-shell ${className}`}
    >
      {count > 99 ? "99+" : count}
    </span>
  );
}
