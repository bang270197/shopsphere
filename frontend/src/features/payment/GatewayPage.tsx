"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { signInHref } from "@/features/identity/safeNext";
import { SimulationPanel } from "@/features/order/SimulationPanel";
import { useHoldCountdown } from "@/features/order/useHoldCountdown";
import { useOrder } from "@/features/order/useOrder";
import { reportPaymentResult } from "@/lib/api";
import { ApiError } from "@/lib/api/errors";
import { formatCountdown, formatVnd } from "@/lib/format";
import type { Order } from "@/lib/models/order";

export const GATEWAY_LABEL = "Cổng thanh toán mô phỏng — không phát sinh giao dịch thật";

const bigButton = "min-h-12 w-full rounded-tile px-6 text-base font-semibold disabled:opacity-60";

function GatewayCard({ order, reload }: { order: Order; reload: () => void }) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const { remainingMs } = useHoldCountdown(order.expiresAt, reload);

  async function report(result: "success" | "failure") {
    setBusy(true);
    setError(null);
    try {
      await reportPaymentResult(order.code, result);
      router.push(`/don-hang/${order.code}`);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không thể gửi kết quả thanh toán. Vui lòng thử lại.");
      setBusy(false);
    }
  }

  return (
    <div className="mx-auto max-w-md overflow-hidden rounded-slot bg-shell shadow-lg ring-1 ring-line">
      <div aria-hidden="true" className="h-3 bg-[repeating-linear-gradient(135deg,var(--color-marigold)_0_12px,var(--color-ink)_12px_24px)]" />
      <div className="space-y-5 p-5 md:p-6">
        <header>
          <h1 className="font-display text-xl font-bold leading-snug tracking-tight">{GATEWAY_LABEL}</h1>
          <p className="mt-1 text-sm text-ink-soft">Chọn kết quả để mô phỏng giao dịch. Không cần nhập thông tin thẻ.</p>
        </header>

        <dl className="divide-y divide-line rounded-tile bg-mist px-4 text-sm">
          <div className="flex items-baseline justify-between gap-3 py-3">
            <dt className="text-ink-soft">Mã đơn hàng</dt>
            <dd data-testid="gateway-order-code" className="font-semibold">
              {order.code}
            </dd>
          </div>
          <div className="flex items-baseline justify-between gap-3 py-3">
            <dt className="text-ink-soft">Số tiền thanh toán</dt>
            <dd data-testid="gateway-amount" className="font-display text-2xl font-bold">
              {formatVnd(order.total)}
            </dd>
          </div>
          <div className="flex items-baseline justify-between gap-3 py-3">
            <dt className="text-ink-soft">Giữ hàng còn lại</dt>
            <dd role="timer" aria-live="off" data-testid="hold-countdown" className="font-display text-2xl font-bold tabular-nums">
              {remainingMs === null ? "--:--" : formatCountdown(remainingMs)}
            </dd>
          </div>
        </dl>

        {error && (
          <p role="alert" className="rounded-tile bg-sale-soft px-3 py-2 text-sm text-sale-deep">
            {error}
          </p>
        )}

        <div className="space-y-3">
          <button type="button" disabled={busy} onClick={() => void report("success")} className={`${bigButton} bg-lagoon text-shell hover:bg-lagoon-deep`}>
            Thanh toán thành công
          </button>
          <button type="button" disabled={busy} onClick={() => void report("failure")} className={`${bigButton} border-2 border-sale bg-shell text-sale-deep hover:bg-sale-soft`}>
            Thanh toán thất bại
          </button>
          <Link href={`/don-hang/${order.code}`} className="grid min-h-11 place-items-center text-sm font-semibold text-lagoon underline-offset-4 hover:underline">
            Hủy và quay lại
          </Link>
          <p className="text-center text-xs text-ink-soft">Quay lại không hủy đơn hàng: hàng vẫn được giữ đến hết thời gian giữ hàng.</p>
        </div>
      </div>
    </div>
  );
}

/** /thanh-toan/cong-thanh-toan/[ma]: the simulated gateway. Only an order awaiting payment may be here. */
export function GatewayPage({ code }: { code: string }) {
  const router = useRouter();
  const state = useOrder(code);
  const status = state.status === "ready" ? state.order.status : undefined;

  useEffect(() => {
    if (state.status === "unauthenticated") router.replace(signInHref(`/thanh-toan/cong-thanh-toan/${code}`));
    else if (state.status === "not-found" || state.status === "error" || (status !== undefined && status !== "PENDING_PAYMENT")) router.replace(`/don-hang/${code}`);
  }, [state.status, status, code, router]);

  if (state.status !== "ready" || state.order.status !== "PENDING_PAYMENT") {
    return (
      <div className="mx-auto max-w-md px-3 pt-8">
        <div role="status" aria-label="Đang tải cổng thanh toán" className="h-64 animate-pulse rounded-slot bg-line" />
      </div>
    );
  }
  return (
    <div className="px-3 py-8 md:py-12">
      <GatewayCard order={state.order} reload={state.reload} />
      <div className="mx-auto max-w-md">
        <SimulationPanel order={state.order} />
      </div>
    </div>
  );
}
