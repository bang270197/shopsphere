"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { signInHref } from "@/features/identity/safeNext";
import { TRACKING } from "@/lib/labels/vi";
import type { Order } from "@/lib/models/order";
import { canTrackOrder } from "@/lib/orderRules";
import { Message } from "./OrderPage";
import { listHrefFromParam, listSearchOf, orderDetailHref, trackingHref } from "./orderListUrl";
import { OrderStateBanner } from "./OrderStateBanner";
import { HistoryList } from "./OrderStateExtras";
import { SimulationPanel } from "./SimulationPanel";
import { OrderStatusCard, PaymentStatusCard } from "./StatusCards";
import { StepProgress } from "./StepProgress";
import { TrackingShippingCard } from "./TrackingShippingCard";
import { trackingViewModel } from "./trackingViewModel";
import { useHoldCountdown } from "./useHoldCountdown";
import { useOrder } from "./useOrder";
import { useRefreshWhileVisible } from "./useRefreshWhileVisible";

/** Says the stage out loud (polite live region) when it changes while the page is open; silent on first render. */
function StageAnnouncer({ text }: { text: string }) {
  const [seen, setSeen] = useState(text);
  const [said, setSaid] = useState("");
  if (seen !== text) {
    setSeen(text);
    setSaid(text);
  }
  return (
    <p role="status" aria-live="polite" data-testid="stage-announcer" className="sr-only">
      {said}
    </p>
  );
}

const skeleton = (
  <div className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
    <div role="status" aria-label="Đang tải đơn hàng" className="h-64 animate-pulse rounded-slot bg-line" />
  </div>
);

function ReadyTracking({ order, reload }: { order: Order; reload: () => void }) {
  const listHref = listHrefFromParam(useSearchParams().get("from"));
  const detailHref = orderDetailHref(order.code, listSearchOf(listHref));
  const { nowMs } = useHoldCountdown(order.status === "PENDING_PAYMENT" ? order.expiresAt : undefined, reload);
  useRefreshWhileVisible(reload);
  const model = trackingViewModel(order, nowMs ?? Date.parse(order.updatedAt));
  const link = "inline-flex min-h-11 items-center justify-center rounded-tile px-4 text-sm font-semibold";
  return (
    <>
      <div className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
        <Breadcrumb
          items={[
            { label: "Trang chủ", href: "/" },
            { label: "Đơn hàng của tôi", href: listHref },
            { label: order.code, href: detailHref },
            { label: TRACKING.title },
          ]}
        />
      </div>
      <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8">
        <header className="mb-4 flex flex-col gap-3 md:flex-row md:items-end md:justify-between">
          <h1 className="font-display text-2xl font-bold tracking-tight md:text-3xl">
            {TRACKING.title} <span data-testid="order-code" className="block font-mono text-xl tracking-wide md:inline md:text-2xl">{order.code}</span>
          </h1>
          <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
            <Link href={detailHref} className={`${link} bg-lagoon text-shell hover:bg-lagoon-deep`}>
              {TRACKING.viewDetail}
            </Link>
            <Link href={listHref} className={`${link} px-1 text-lagoon underline-offset-4 hover:underline`}>
              <span aria-hidden="true" className="mr-1">←</span>
              {TRACKING.backToList}
            </Link>
          </div>
        </header>

        <OrderStateBanner model={model.banner} code={order.code} headingAs="h2" detail showActions />
        <StageAnnouncer text={model.announcement} />

        <div className="mt-5 grid items-start gap-5 md:grid-cols-2">
          <OrderStatusCard order={order} />
          <PaymentStatusCard order={order} notes={model.banner.paymentNotes} />
        </div>

        <div className="mt-5 space-y-5">
          {model.steps && <StepProgress steps={model.steps} terminal={model.terminal} />}
          {model.history && <HistoryList entries={model.history} />}
          {model.shipping && <TrackingShippingCard rows={model.shipping.rows} />}
        </div>
      </div>
      <SimulationPanel order={order} />
    </>
  );
}

/**
 * /don-hang/[ma]/theo-doi: where the signed-in customer's order is in its delivery, drawn from the stored order only.
 * Signed out goes to sign-in and back; another customer's order reads as "not found"; an order without a lifecycle
 * (stock check, refused for stock) goes to the detail page, which explains it.
 */
export function TrackingPage({ code }: { code: string }) {
  const router = useRouter();
  const from = useSearchParams().get("from");
  const state = useOrder(code);
  const ready = state.status === "ready" ? state.order : undefined;
  const untrackable = ready !== undefined && !canTrackOrder(ready);

  useEffect(() => {
    if (state.status === "unauthenticated") router.replace(signInHref(trackingHref(code, from ? listSearchOf(listHrefFromParam(from)) : undefined)));
  }, [state.status, code, from, router]);

  useEffect(() => {
    if (untrackable) router.replace(orderDetailHref(code, from ? listSearchOf(listHrefFromParam(from)) : undefined));
  }, [untrackable, code, from, router]);

  if (state.status === "loading" || state.status === "unauthenticated" || untrackable) return skeleton;
  if (state.status === "not-found") return <Message title="Không tìm thấy đơn hàng" text="Đơn hàng này không tồn tại hoặc không thuộc tài khoản của bạn." />;
  if (state.status === "error") return <Message title="Không thể tải đơn hàng" text="Dữ liệu đơn hàng không thể xác minh. Vui lòng thử lại sau." />;
  return <ReadyTracking order={state.order} reload={state.reload} />;
}
