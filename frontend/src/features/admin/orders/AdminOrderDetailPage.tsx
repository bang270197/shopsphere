"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useCallback, useRef, useState } from "react";
import { Toast, type ToastData } from "@/components/Toast";
import { DeliveryProgress } from "@/features/order/DeliveryProgress";
import { deliverySteps } from "@/features/order/orderStateViewModel";
import { OrderStatusBadge, PaymentStatusBadge } from "@/features/order/StatusBadges";
import { formatDateTime, formatVnd } from "@/lib/format";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import type { Order } from "@/lib/models/order";
import { can } from "@/lib/permissions";
import { useRefreshWhileVisible } from "@/features/order/useRefreshWhileVisible";
import { ListSkeleton, LoadFailure } from "../shared/LoadStates";
import { useStaff } from "../useStaff";
import { adminOrderActions, type AdminOrderAction } from "./adminOrderActions";
import { listHrefFromParam } from "./adminOrderUrl";
import { refundedAmount, unitCount } from "./adminOrderViewModel";
import { AdminLineList } from "./AdminLineList";
import { AddressCard, Card, CustomerCard, GeneralCard, HistoryTimeline, PaymentCard, ShippingCard, ShortagesCard } from "./OrderDetailParts";
import { StaffCancelDialog } from "./StaffCancelDialog";
import { StartProcessingDialog } from "./StartProcessingDialog";
import { useAdminOrder } from "./useAdminOrders";

const T = ORDER_ADMIN.detail;

const EMPHASIS: Record<AdminOrderAction["emphasis"], string> = {
  primary: "bg-lagoon text-shell hover:bg-lagoon-deep",
  danger: "border-2 border-sale bg-shell text-sale-deep hover:bg-sale-soft",
  quiet: "border-2 border-line bg-shell text-ink hover:bg-mist",
};
const actionClass = "inline-flex min-h-10 items-center justify-center whitespace-nowrap rounded-tile px-4 text-sm font-semibold";

type DialogState = { kind: "start"; order: Order } | { kind: "cancel"; order: Order };

function StatusSlots({ order }: { order: Order }) {
  return (
    <dl className="flex divide-x divide-line overflow-hidden rounded-tile bg-shell ring-1 ring-line">
      <div className="px-4 py-2.5">
        <dt className="mb-1 text-xs text-ink-soft">{T.orderStatus}</dt>
        <dd data-testid="order-status">
          <OrderStatusBadge status={order.status} size="sm" />
        </dd>
      </div>
      <div className="px-4 py-2.5">
        <dt className="mb-1 text-xs text-ink-soft">{T.paymentStatus}</dt>
        <dd data-testid="payment-status">
          <PaymentStatusBadge order={order} size="sm" />
        </dd>
      </div>
    </dl>
  );
}

function Missing({ listHref }: { listHref: string }) {
  return (
    <section className="mx-auto max-w-xl rounded-tile bg-shell p-8 text-center ring-1 ring-line">
      <h1 className="font-display text-xl font-bold">{T.notFoundTitle}</h1>
      <p className="mx-auto mt-2 max-w-[46ch] text-sm leading-6 text-ink-soft">{T.notFoundBody}</p>
      <Link href={listHref} className="mt-5 inline-flex min-h-10 items-center rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep">
        {T.back}
      </Link>
    </section>
  );
}

/** /admin/don-hang/[ma]: one order for staff: statuses, customer, lines, payment tracking, shipping, history with who did what, and the actions their permissions allow. */
export function AdminOrderDetailPage({ code }: { code: string }) {
  const { access } = useStaff();
  const params = useSearchParams();
  const load = useAdminOrder(code);
  useRefreshWhileVisible(load.reload);
  const listHref = listHrefFromParam(params.get("from"));
  const [dialog, setDialog] = useState<DialogState | null>(null);
  const [toast, setToast] = useState<ToastData | null>(null);
  const toastId = useRef(0);
  const closeToast = useCallback(() => setToast(null), []);
  const say = (title: string, detail?: string) => {
    toastId.current += 1;
    setToast({ id: toastId.current, title, detail });
  };

  const back = (
    <Link href={listHref} className="inline-flex min-h-9 items-center gap-1.5 text-sm font-semibold text-lagoon hover:underline">
      <span aria-hidden="true">←</span>
      {T.back}
    </Link>
  );

  if (load.status === "loading") return <ListSkeleton label={T.loading} rows={4} rowClass="h-24" />;
  if (load.status === "missing") return <Missing listHref={listHref} />;
  if (load.status !== "ready") {
    return (
      <div className="space-y-4">
        {back}
        <LoadFailure message={T.loadError} retryLabel={ORDER_ADMIN.retry} onRetry={load.reload} />
      </div>
    );
  }

  const { order, customer } = load.data;
  const actions = adminOrderActions(order, access.staff);
  const canManage = can(access.staff, "orders.manage");
  const steps = deliverySteps(order);

  return (
    <div className="space-y-4">
      {back}
      <header className="flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
        <div className="min-w-0">
          <h1 className="font-display text-2xl font-bold tracking-tight">
            Đơn hàng <span data-testid="order-code" className="font-mono text-xl tracking-wide md:text-2xl">{order.code}</span>
          </h1>
          <p className="mt-1 text-sm text-ink-soft">{T.placedAt(formatDateTime(order.placedAt))}</p>
        </div>
        <StatusSlots order={order} />
      </header>

      <section aria-label={T.actions} className="flex flex-wrap items-center gap-2 rounded-slot bg-shell p-3 ring-1 ring-line">
        {actions.map((action) =>
          action.kind === "link" && action.href ? (
            <Link key={action.id} href={action.href} className={`${actionClass} ${EMPHASIS[action.emphasis]}`}>
              {action.label}
            </Link>
          ) : (
            <button key={action.id} type="button" onClick={() => setDialog({ kind: action.id === "cancel" ? "cancel" : "start", order })} className={`${actionClass} ${EMPHASIS[action.emphasis]}`}>
              {action.label}
            </button>
          ),
        )}
        {!canManage && (
          <p className="text-sm font-medium text-slate-deep" data-testid="read-only-note">
            {ORDER_ADMIN.readOnly}
          </p>
        )}
        {canManage && actions.every((a) => a.kind === "link") && <p className="text-sm text-ink-soft">{T.noActions}</p>}
      </section>

      <div className="grid items-start gap-4 xl:grid-cols-[minmax(0,1fr)_21rem]">
        <div className="min-w-0 space-y-4">
          <ShortagesCard order={order} />
          <Card title={T.items}>
            <p className="mt-0.5 text-xs text-ink-soft">{T.itemsCount(order.lines.length, unitCount(order))}</p>
            <div className="-mx-4 mt-2 md:-mx-5">
              <AdminLineList lines={order.lines} />
            </div>
          </Card>
          <PaymentCard order={order} />
          {steps && <DeliveryProgress steps={steps} />}
          <HistoryTimeline order={order} />
        </div>
        <div className="min-w-0 space-y-4">
          <GeneralCard order={order} />
          <CustomerCard customer={customer} />
          <AddressCard order={order} />
          <ShippingCard order={order} />
        </div>
      </div>

      {dialog?.kind === "start" && (
        <StartProcessingDialog
          order={dialog.order}
          onClose={() => setDialog(null)}
          onRefused={load.reload}
          onStarted={(started) => {
            load.reload();
            say(T.toastStarted(started.code));
          }}
        />
      )}
      {dialog?.kind === "cancel" && (
        <StaffCancelDialog
          order={dialog.order}
          onClose={() => setDialog(null)}
          onRefused={load.reload}
          onCancelled={(cancelled) => {
            load.reload();
            const refunded = refundedAmount(cancelled) - refundedAmount(dialog.order);
            say(T.toastCancelled(cancelled.code), refunded > 0 ? T.toastCancelledRefund(formatVnd(refunded)) : T.toastCancelledNoRefund);
          }}
        />
      )}
      <Toast toast={toast} onClose={closeToast} />
    </div>
  );
}
