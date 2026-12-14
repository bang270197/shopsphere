import { useId } from "react";
import { OrderActions } from "./OrderActions";
import { DeliverySection, GeneralSection, PaymentSection } from "./OrderDetailSections";
import { OrderStateBanner } from "./OrderStateBanner";
import { OrderStateExtras } from "./OrderStateExtras";
import { orderDetailViewModel } from "./orderDetailViewModel";
import { PricedLineList } from "./PricedLines";
import { useProductLinks } from "./useProductLinks";
import type { Order } from "@/lib/models/order";

interface OrderViewProps {
  order: Order;
  /** Adapter time in ms; decides the hold countdown and which actions are allowed. Defaults to the order's last update. */
  nowMs?: number;
  /** Opens the cancel confirmation (the button is shown only when the order may be cancelled). */
  onCancel?: () => void;
  /** Where "Quay lại danh sách đơn hàng" goes: the list with the filters the customer came from. */
  listHref?: string;
}

/**
 * The order detail page content (0014), rendered purely from the stored order (the price and address snapshot): no
 * fresh calculation. The 0011 status banner sits on top, then five groups: general information, products, delivery,
 * payment (with refunds) and actions. All of it comes from `orderDetailViewModel`; order status and payment status
 * are always two separate labelled badges.
 */
export function OrderView({ order, nowMs, onCancel, listHref }: OrderViewProps) {
  const linesId = useId();
  const model = orderDetailViewModel(order, nowMs ?? Date.parse(order.updatedAt), { listHref });
  const productHref = useProductLinks(order.lines);
  return (
    <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8">
      <h1 className="mb-4 font-display text-2xl font-bold tracking-tight md:text-3xl">
        Đơn hàng <span data-testid="order-code" className="font-mono text-xl tracking-wide md:text-2xl">{order.code}</span>
      </h1>
      <OrderStateBanner model={model.state} code={order.code} headingAs="h2" detail />
      <div className="mt-5 empty:hidden">
        <OrderStateExtras model={model.state} omitShipping />
      </div>

      <div className="mt-5 grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_24rem]">
        <div className="min-w-0 space-y-5">
          <GeneralSection general={model.general} />
          <section aria-labelledby={linesId} className="overflow-hidden rounded-slot bg-shell ring-1 ring-line">
            <h2 id={linesId} className="border-b border-line bg-mist px-4 py-2.5 font-display text-base font-semibold">
              Sản phẩm trong đơn
            </h2>
            <PricedLineList lines={order.lines} productHref={productHref} columnHeaders />
          </section>
          <DeliverySection delivery={model.delivery} />
        </div>

        <div className="min-w-0 space-y-5 lg:sticky lg:top-28">
          <PaymentSection payment={model.payment} itemCount={model.itemCount} />
          <OrderActions actions={model.actions} onCancel={onCancel ?? (() => undefined)} />
        </div>
      </div>
    </div>
  );
}
