import { formatVnd } from "@/lib/format";

interface Totals {
  subtotal: number;
  shippingFee: number;
  discount: number;
  total: number;
}

/**
 * The money breakdown as a receipt: goods, shipping, discount (only when there is one) and the total.
 * Used for both the live quote at checkout and the stored snapshot on the order page.
 */
export function ReceiptTotals({
  totals,
  itemCount,
  totalTestId = "order-total",
  labels,
}: {
  totals: Totals;
  itemCount: number;
  totalTestId?: string;
  /** Wording for a placed order ("Tổng tiền hàng", "Tổng giá trị đơn hàng"); checkout keeps the provisional "Tạm tính" / "Tổng cộng". */
  labels?: { subtotal: string; total: string };
}) {
  return (
    <dl className="text-sm">
      <div className="flex items-baseline justify-between gap-3 py-1">
        <dt className="text-ink-soft">{labels ? labels.subtotal : `Tạm tính (${itemCount} sản phẩm)`}</dt>
        <dd data-testid="receipt-subtotal" className="font-medium">
          {formatVnd(totals.subtotal)}
        </dd>
      </div>
      <div className="flex items-baseline justify-between gap-3 py-1">
        <dt className="text-ink-soft">Phí vận chuyển</dt>
        <dd data-testid="receipt-shipping" className="font-medium">
          {totals.shippingFee === 0 ? <span className="text-lagoon-deep">Miễn phí</span> : formatVnd(totals.shippingFee)}
        </dd>
      </div>
      {totals.discount > 0 && (
        <div className="flex items-baseline justify-between gap-3 py-1">
          <dt className="text-ink-soft">Giảm giá</dt>
          <dd className="font-medium text-sale-deep">−{formatVnd(totals.discount)}</dd>
        </div>
      )}
      <div className="mt-3 border-t-2 border-dashed border-line pt-3">
        <dt className="text-sm font-semibold">{labels ? labels.total : "Tổng cộng"}</dt>
        <dd data-testid={totalTestId} className="mt-0.5 font-display text-3xl font-bold leading-tight">
          {formatVnd(totals.total)}
        </dd>
      </div>
    </dl>
  );
}
