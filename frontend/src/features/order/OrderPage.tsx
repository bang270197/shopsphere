"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { Toast, type ToastData } from "@/components/Toast";
import { signInHref } from "@/features/identity/safeNext";
import { formatVnd } from "@/lib/format";
import type { Order } from "@/lib/models/order";
import { CancelOrderDialog } from "./CancelOrderDialog";
import { listHrefFromParam } from "./orderListUrl";
import { OrderView } from "./OrderView";
import { SimulationPanel } from "./SimulationPanel";
import { useHoldCountdown } from "./useHoldCountdown";
import { useOrder } from "./useOrder";

export function Message({ title, text }: { title: string; text: string }) {
  return (
    <div className="mx-auto max-w-lg px-3 py-16 text-center">
      <h1 className="font-display text-2xl font-bold">{title}</h1>
      <p className="mt-2 text-sm text-ink-soft">{text}</p>
      <Link href="/" className="mt-6 inline-grid min-h-11 place-items-center rounded-tile bg-lagoon px-6 text-sm font-semibold text-shell hover:bg-lagoon-deep">
        Về trang chủ
      </Link>
    </div>
  );
}

/** A loaded order: follows the hold clock (re-reading by itself at zero) and owns the cancel confirmation and its toast. */
function ReadyOrder({ order, reload }: { order: Order; reload: () => void }) {
  const [cancelling, setCancelling] = useState(false);
  const [toast, setToast] = useState<ToastData | null>(null);
  const closeToast = useCallback(() => setToast(null), []);
  const listHref = listHrefFromParam(useSearchParams().get("from"));
  const { nowMs } = useHoldCountdown(order.status === "PENDING_PAYMENT" ? order.expiresAt : undefined, reload);
  return (
    <>
      <div className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
        <Breadcrumb items={[{ label: "Trang chủ", href: "/" }, { label: "Đơn hàng của tôi", href: "/don-hang" }, { label: order.code }]} />
      </div>
      <OrderView order={order} nowMs={nowMs ?? undefined} onCancel={() => setCancelling(true)} listHref={listHref} />
      <CancelOrderDialog
        order={order}
        open={cancelling}
        onClose={() => setCancelling(false)}
        onCancelled={(cancelled) => {
          const refund = cancelled.refunds.reduce((sum, r) => sum + r.amount, 0);
          setToast({
            id: Date.now(),
            title: "Đã hủy đơn hàng",
            detail: refund > 0 ? `Số tiền ${formatVnd(refund)} sẽ được hoàn lại (mô phỏng).` : "Hàng đang giữ cho bạn đã được nhả về kho.",
          });
          reload();
        }}
        onRefused={reload}
      />
      <Toast toast={toast} onClose={closeToast} />
      <SimulationPanel order={order} />
    </>
  );
}

/** /don-hang/[ma]: the stored order of the signed-in customer, shown as one of the ten order states. */
export function OrderPage({ code }: { code: string }) {
  const router = useRouter();
  const state = useOrder(code);

  useEffect(() => {
    if (state.status === "unauthenticated") router.replace(signInHref(`/don-hang/${code}`));
  }, [state.status, code, router]);

  if (state.status === "loading" || state.status === "unauthenticated") {
    return (
      <div className="mx-auto max-w-7xl px-3 pt-4 md:px-8">
        <div role="status" aria-label="Đang tải đơn hàng" className="h-64 animate-pulse rounded-slot bg-line" />
      </div>
    );
  }
  if (state.status === "not-found") return <Message title="Không tìm thấy đơn hàng" text="Đơn hàng này không tồn tại hoặc không thuộc tài khoản của bạn." />;
  if (state.status === "error") return <Message title="Không thể tải đơn hàng" text="Dữ liệu đơn hàng không thể xác minh. Vui lòng thử lại sau." />;
  return <ReadyOrder order={state.order} reload={state.reload} />;
}
