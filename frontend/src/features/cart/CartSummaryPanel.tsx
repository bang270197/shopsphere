import Link from "next/link";
import { formatVnd } from "@/lib/format";
import type { CartSummary } from "./cartLines";

export const CHECKOUT_HREF = "/thanh-toan";
const primary = "grid min-h-12 w-full place-items-center rounded-tile bg-lagoon px-6 text-base font-semibold text-shell hover:bg-lagoon-deep";

export function blockedMessage(blockingCount: number): string {
  return `Có ${blockingCount} sản phẩm không thể mua. Hãy xóa chúng khỏi giỏ hàng để tiếp tục thanh toán.`;
}

/** "Tiến hành thanh toán": a link when checkout is possible, a disabled button (with the reason) otherwise. */
export function CheckoutButton({ summary, describedBy, className = "" }: { summary: CartSummary; describedBy?: string; className?: string }) {
  return summary.canCheckout ? (
    <Link href={CHECKOUT_HREF} className={`${primary} ${className}`}>
      Tiến hành thanh toán
    </Link>
  ) : (
    <button type="button" disabled aria-describedby={describedBy} className={`${primary} cursor-not-allowed !bg-line !text-ink-soft ${className}`}>
      Tiến hành thanh toán
    </button>
  );
}

/** Order summary: provisional subtotal, the note about what checkout adds, checkout and continue-shopping actions. */
export function CartSummaryPanel({ summary, continueHref }: { summary: CartSummary; continueHref: string }) {
  const blocked = summary.blockingCount > 0;
  return (
    <section aria-labelledby="cart-summary-heading" className="overflow-hidden rounded-slot bg-shell ring-1 ring-line">
      <div aria-hidden="true" className="h-1.5 bg-marigold" />
      <div className="p-4 md:p-5">
        <h2 id="cart-summary-heading" className="font-display text-lg font-semibold">
          Tóm tắt giỏ hàng
        </h2>
        <dl className="mt-4 border-t-2 border-dashed border-line pt-4">
          <dt className="text-sm text-ink-soft">Tạm tính ({summary.itemCount} sản phẩm)</dt>
          <dd data-testid="subtotal" className="mt-0.5 font-display text-3xl font-bold">
            {formatVnd(summary.subtotal)}
          </dd>
        </dl>
        <p className="mt-2 text-xs leading-5 text-ink-soft">Phí vận chuyển và mã giảm giá (nếu có) sẽ được tính ở bước thanh toán.</p>
        {blocked && (
          <p id="cart-blocked-panel" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-xs font-medium leading-5 text-sale-deep">
            {blockedMessage(summary.blockingCount)}
          </p>
        )}
        <CheckoutButton summary={summary} describedBy="cart-blocked-panel" className="mt-4 hidden lg:grid" />
        <Link href={continueHref} className="mt-3 block py-2 text-center text-sm font-semibold text-lagoon hover:underline">
          Tiếp tục mua sắm
        </Link>
      </div>
    </section>
  );
}

/** Mobile bottom bar: always-visible subtotal and checkout button. */
export function CartMobileBar({ summary }: { summary: CartSummary }) {
  return (
    <div
      aria-label="Thanh toán nhanh"
      role="region"
      className="sticky bottom-0 z-30 -mx-3 mt-6 flex items-center gap-3 border-t border-line bg-shell px-3 py-2.5 shadow-[0_-4px_12px_rgb(20_33_61/0.08)] lg:hidden"
    >
      <div className="min-w-0 flex-1">
        <p className="text-xs text-ink-soft">Tạm tính</p>
        <p data-testid="subtotal-bar" className="truncate font-display text-lg font-bold leading-tight">
          {formatVnd(summary.subtotal)}
        </p>
      </div>
      <CheckoutButton summary={summary} describedBy="cart-blocked-panel" className="!w-auto shrink-0" />
    </div>
  );
}
