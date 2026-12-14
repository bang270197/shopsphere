"use client";

import { useState } from "react";
import { ReceiptTotals } from "@/features/order/ReceiptTotals";
import { FREE_SHIPPING_THRESHOLD } from "@/lib/api/pricing";
import { formatVnd } from "@/lib/format";
import type { Quote } from "@/lib/models/order";

function itemCount(quote: Quote): number {
  return quote.lines.reduce((sum, l) => sum + l.quantity, 0);
}

function FreeShippingHint({ quote }: { quote: Quote }) {
  if (quote.shippingFee === 0) return null;
  return (
    <p className="mt-3 rounded-tile bg-marigold-soft px-3 py-2 text-xs leading-5 text-amber-deep">
      Mua thêm {formatVnd(FREE_SHIPPING_THRESHOLD - quote.subtotal)} để được miễn phí vận chuyển.
    </p>
  );
}

/** Desktop order summary, sticky beside the sections: the system's quote as a receipt. */
export function SummaryPanel({ quote }: { quote: Quote | null }) {
  return (
    <section aria-labelledby="checkout-summary-heading" className="hidden overflow-hidden rounded-slot bg-shell ring-1 ring-line lg:block">
      <div aria-hidden="true" className="h-1.5 bg-marigold" />
      <div className="p-5">
        <h2 id="checkout-summary-heading" className="font-display text-lg font-semibold">
          Tóm tắt đơn hàng
        </h2>
        <div className="mt-3">
          {quote ? (
            <>
              <ReceiptTotals totals={quote} itemCount={itemCount(quote)} totalTestId="summary-total" />
              <FreeShippingHint quote={quote} />
            </>
          ) : (
            <div role="status" aria-label="Đang tính giá" className="h-40 animate-pulse rounded-tile bg-line" />
          )}
        </div>
        <p className="mt-4 text-xs leading-5 text-ink-soft">Giá và tổng tiền do hệ thống tính và không thể chỉnh sửa. Đơn hàng sẽ ghi lại đúng mức giá bạn xác nhận.</p>
      </div>
    </section>
  );
}

interface MobileBarProps {
  quote: Quote | null;
  label: string;
  disabled: boolean;
  busy: boolean;
  onConfirm: () => void;
  describedBy?: string;
}

/** Phone layout: the summary collapses into a bar with the total, a details toggle and the order button. */
export function MobileBar({ quote, label, disabled, busy, onConfirm, describedBy }: MobileBarProps) {
  const [open, setOpen] = useState(false);
  return (
    <div role="region" aria-label="Tổng tiền đơn hàng" className="sticky bottom-0 z-30 -mx-3 mt-6 border-t border-line bg-shell px-3 pb-2.5 pt-2 shadow-[0_-4px_12px_rgb(20_33_61/0.08)] lg:hidden">
      {open && quote && (
        <div id="checkout-bar-details" className="mb-2 border-b border-line pb-2">
          <ReceiptTotals totals={quote} itemCount={itemCount(quote)} totalTestId="bar-detail-total" />
          <FreeShippingHint quote={quote} />
        </div>
      )}
      <div className="flex items-center gap-3">
        <button type="button" aria-expanded={open} aria-controls="checkout-bar-details" disabled={!quote} onClick={() => setOpen((o) => !o)} className="min-w-0 flex-1 rounded-tile py-1 text-left disabled:cursor-default">
          <span className="block text-xs text-ink-soft">
            Tổng cộng <span aria-hidden="true">{open ? "▴" : "▾"}</span>
            <span className="sr-only">{open ? " (thu gọn chi tiết)" : " (xem chi tiết)"}</span>
          </span>
          <span data-testid="bar-total" className="block truncate font-display text-lg font-bold leading-tight">
            {quote ? formatVnd(quote.total) : "…"}
          </span>
        </button>
        <button type="button" disabled={disabled} aria-describedby={describedBy} onClick={onConfirm} className="grid min-h-12 shrink-0 place-items-center rounded-tile bg-lagoon px-6 text-base font-semibold text-shell hover:bg-lagoon-deep disabled:cursor-not-allowed disabled:bg-line disabled:text-ink-soft">
          {busy ? "Đang đặt…" : label}
        </button>
      </div>
    </div>
  );
}
