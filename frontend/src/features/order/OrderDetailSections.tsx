import { useId } from "react";
import { formatDateTime, formatVnd } from "@/lib/format";
import type { DeliveryInfo, GeneralInfo, PaymentInfo } from "./orderDetailViewModel";
import { REFUND_NONE_RECORDED } from "./orderDetailViewModel";
import { OrderStatusBadge, PaymentDisplayBadge } from "./StatusBadges";
import { ReceiptTotals } from "./ReceiptTotals";

const card = "rounded-slot bg-shell p-4 ring-1 ring-line md:p-5";
const heading = "font-display text-base font-semibold";

/** Group 1: order code, order date and the two statuses, each in its own labelled place (they never merge). */
export function GeneralSection({ general }: { general: GeneralInfo }) {
  const id = useId();
  return (
    <section aria-labelledby={id} className={card}>
      <h2 id={id} className={heading}>
        Thông tin chung
      </h2>
      <dl className="mt-3 grid gap-x-8 gap-y-4 sm:grid-cols-2">
        <div>
          <dt className="text-sm text-ink-soft">Mã đơn hàng</dt>
          <dd className="mt-1 font-mono text-base font-semibold tracking-wide">{general.code}</dd>
        </div>
        <div>
          <dt className="text-sm text-ink-soft">Ngày đặt hàng</dt>
          <dd className="mt-1 text-base font-medium">
            <time dateTime={general.placedAt}>{formatDateTime(general.placedAt)}</time>
          </dd>
        </div>
        <div>
          <dt className="mb-1 text-sm text-ink-soft">Trạng thái đơn hàng</dt>
          <dd>
            <OrderStatusBadge status={general.status} />
          </dd>
        </div>
        <div>
          <dt className="mb-1 text-sm text-ink-soft">Trạng thái thanh toán</dt>
          <dd>
            <PaymentDisplayBadge display={general.payment} />
          </dd>
        </div>
      </dl>
    </section>
  );
}

/** Group 3: the delivery address snapshot and the delivery details staff have entered; never a guess. */
export function DeliverySection({ delivery }: { delivery: DeliveryInfo }) {
  const id = useId();
  return (
    <section aria-labelledby={id} className={card}>
      <h2 id={id} className={heading}>
        Thông tin giao hàng
      </h2>
      <dl className="mt-3 grid gap-x-8 gap-y-3 text-sm sm:grid-cols-[auto_1fr]">
        <dt className="text-ink-soft">Người nhận</dt>
        <dd data-testid="delivery-recipient" className="font-semibold">
          {delivery.recipient}
        </dd>
        <dt className="text-ink-soft">Số điện thoại</dt>
        <dd data-testid="delivery-phone" className="font-medium">
          {delivery.phone}
        </dd>
        <dt className="text-ink-soft">Địa chỉ giao hàng</dt>
        <dd data-testid="delivery-address" className="font-medium">
          {delivery.address}
          {delivery.addressLabel && <span className="ml-2 inline-block rounded-full bg-mist px-2 py-0.5 align-middle text-xs font-semibold text-ink-soft">{delivery.addressLabel}</span>}
        </dd>
        {delivery.method && (
          <>
            <dt className="text-ink-soft">Hình thức giao hàng</dt>
            <dd className="font-medium">{delivery.method}</dd>
          </>
        )}
        {delivery.rows.map((row) => (
          <div key={row.label} className="contents">
            <dt className="text-ink-soft">{row.label}</dt>
            <dd className="font-medium">{row.value}</dd>
          </div>
        ))}
      </dl>
      {delivery.note && (
        <p data-testid="delivery-note" className="mt-4 rounded-tile border-2 border-dashed border-line bg-mist px-3 py-2.5 text-sm leading-6 text-ink-soft">
          {delivery.note}
        </p>
      )}
    </section>
  );
}

function RefundBlock({ refund }: { refund: NonNullable<PaymentInfo["refund"]> }) {
  const id = useId();
  return (
    <section aria-labelledby={id} data-testid="refund-info" className="mt-4 rounded-tile bg-sky-soft p-3.5">
      <h3 id={id} className="text-sm font-semibold text-sky-deep">
        Thông tin hoàn tiền <span className="font-normal">(mô phỏng)</span>
      </h3>
      {refund.entries.length > 0 ? (
        <ul className="mt-2 divide-y divide-sky-deep/15 text-sm">
          {refund.entries.map((entry, i) => (
            <li key={`${entry.at}-${i}`} data-testid="refund-entry" className="flex items-baseline justify-between gap-3 py-2">
              <span className="min-w-0">
                <span className="block font-medium">{entry.reason}</span>
                <time dateTime={entry.at} className="text-xs text-ink-soft">
                  {formatDateTime(entry.at)}
                </time>
              </span>
              <span className="shrink-0 font-display font-bold">{formatVnd(entry.amount)}</span>
            </li>
          ))}
        </ul>
      ) : (
        <p className="mt-2 text-sm text-ink-soft">{REFUND_NONE_RECORDED}</p>
      )}
      <dl className="mt-2 space-y-1 border-t border-sky-deep/25 pt-2 text-sm">
        <div className="flex items-baseline justify-between gap-3">
          <dt className="text-ink-soft">Tổng tiền đã hoàn</dt>
          <dd data-testid="refund-total" className="font-semibold">
            {formatVnd(refund.totalRefunded)}
          </dd>
        </div>
        <div className="flex items-baseline justify-between gap-3">
          <dt className="text-ink-soft">Số tiền thanh toán còn lại</dt>
          <dd data-testid="refund-remaining" className="font-semibold">
            {formatVnd(refund.remainingPaid)}
          </dd>
        </div>
      </dl>
    </section>
  );
}

/** Group 4: method, payment status, the money breakdown from the snapshot, payment notes and refund information. */
export function PaymentSection({ payment, itemCount }: { payment: PaymentInfo; itemCount: number }) {
  const id = useId();
  return (
    <section aria-labelledby={id} className="overflow-hidden rounded-slot bg-shell ring-1 ring-line">
      <div aria-hidden="true" className="h-1.5 bg-marigold" />
      <div className="p-4 md:p-5">
        <h2 id={id} className={heading}>
          Thông tin thanh toán
        </h2>
        <dl className="mt-3 space-y-2 text-sm">
          <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
            <dt className="text-ink-soft">Phương thức</dt>
            <dd data-testid="payment-method" className="text-right font-medium">
              {payment.methodLabel}
            </dd>
          </div>
          <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
            <dt className="text-ink-soft">Trạng thái</dt>
            <dd>
              <PaymentDisplayBadge display={payment.display} />
            </dd>
          </div>
        </dl>
        <div className="mt-3 border-t border-line pt-2">
          <ReceiptTotals totals={payment.totals} itemCount={itemCount} labels={{ subtotal: "Tổng tiền hàng", total: "Tổng giá trị đơn hàng" }} />
        </div>
        {payment.notes.map((note) => (
          <p key={note} className="mt-3 rounded-tile bg-mist px-3 py-2 text-sm leading-6 text-ink-soft">
            {note}
          </p>
        ))}
        {payment.refund && <RefundBlock refund={payment.refund} />}
      </div>
    </section>
  );
}
