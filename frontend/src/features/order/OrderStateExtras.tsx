import { useId } from "react";
import { formatDateTime, formatIsoDate } from "@/lib/format";
import { SHIPPING_INFO_HEADING, STATUS_HISTORY_HEADING } from "@/lib/labels/vi";
import { DeliveryProgress } from "./DeliveryProgress";
import type { OrderStateViewModel } from "./orderStateViewModel";

const panel = "overflow-hidden rounded-slot bg-shell ring-1 ring-line";
const panelHeading = "border-b border-line bg-mist px-4 py-2.5 font-display text-base font-semibold";

function ShortageTable({ shortages }: { shortages: NonNullable<OrderStateViewModel["shortages"]> }) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className={panel}>
      <h2 id={headingId} className={panelHeading}>
        Sản phẩm không đủ số lượng
      </h2>
      <table className="w-full text-sm">
        <thead>
          <tr className="border-b border-line text-left text-xs text-ink-soft">
            <th scope="col" className="px-4 py-2 font-medium">
              Sản phẩm
            </th>
            <th scope="col" className="px-2 py-2 text-right font-medium">
              Bạn yêu cầu
            </th>
            <th scope="col" className="px-4 py-2 text-right font-medium">
              Hiện có
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {shortages.map((s) => (
            <tr key={`${s.productId}${s.variantSku ?? ""}`} data-testid="shortage-row">
              <th scope="row" className="px-4 py-3 text-left font-medium">
                {s.name}
              </th>
              <td className="px-2 py-3 text-right tabular-nums">{s.requested}</td>
              <td className="px-4 py-3 text-right font-semibold tabular-nums text-sale-deep">{s.available}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

function ShippingInfo({ shipping }: { shipping: NonNullable<OrderStateViewModel["shipping"]> }) {
  const rows: [string, string][] = [];
  if (shipping.carrier) rows.push(["Đơn vị vận chuyển", shipping.carrier]);
  if (shipping.trackingCode) rows.push(["Mã vận đơn", shipping.trackingCode]);
  if (shipping.estimatedDelivery) rows.push(["Dự kiến giao", formatIsoDate(shipping.estimatedDelivery)]);
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="rounded-slot bg-shell p-4 ring-1 ring-line">
      <h2 id={headingId} className="font-display text-base font-semibold">
        {SHIPPING_INFO_HEADING}
      </h2>
      {rows.length === 0 ? (
        <p className="mt-2 text-sm text-ink-soft">Chưa có thông tin đơn vị vận chuyển. Chúng tôi sẽ cập nhật khi có.</p>
      ) : (
        <dl className="mt-2 grid gap-x-6 gap-y-1 text-sm sm:grid-cols-[auto_1fr]">
          {rows.map(([label, value]) => (
            <div key={label} className="contents">
              <dt className="text-ink-soft">{label}</dt>
              <dd className="font-medium">{value}</dd>
            </div>
          ))}
        </dl>
      )}
    </section>
  );
}

export function HistoryList({ entries }: { entries: NonNullable<OrderStateViewModel["history"]> }) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="rounded-slot bg-shell p-4 ring-1 ring-line">
      <h2 id={headingId} className="font-display text-base font-semibold">
        {STATUS_HISTORY_HEADING}
      </h2>
      <ul className="mt-2 divide-y divide-line text-sm">
        {entries.map((entry, i) => (
          <li key={`${entry.at}-${i}`} className="flex items-baseline justify-between gap-3 py-2">
            <span className="font-medium">{entry.label}</span>
            <time dateTime={entry.at} className="shrink-0 text-ink-soft">
              {formatDateTime(entry.at)}
            </time>
          </li>
        ))}
      </ul>
    </section>
  );
}

/**
 * What the state shows under the banner: the shortage reason, the delivery progress (only when the order
 * really entered processing), staff-entered shipping info, or a plain history list. Nothing is invented.
 */
export function OrderStateExtras({ model, omitShipping = false }: { model: OrderStateViewModel; /** The detail page shows shipping info in its delivery group. */ omitShipping?: boolean }) {
  const shipping = omitShipping ? undefined : model.shipping;
  const showShipping = shipping && (Object.keys(shipping).length > 0 || model.state === "shipped");
  if (!model.shortages && !model.deliveryProgress && !model.history && !showShipping) return null;
  return (
    <div className="space-y-5">
      {model.shortages && <ShortageTable shortages={model.shortages} />}
      {model.deliveryProgress && <DeliveryProgress steps={model.deliveryProgress} />}
      {showShipping && shipping && <ShippingInfo shipping={shipping} />}
      {model.history && <HistoryList entries={model.history} />}
    </div>
  );
}
