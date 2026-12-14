"use client";

import { useState, type FormEvent } from "react";
import { advanceOrder, fastForward, markCodPaid, refundOrder, reportPaymentResult } from "@/lib/api";
import { simulationToolsEnabled } from "@/lib/api/adapterMode";
import { refundableAmount } from "@/lib/api/orderEngine";
import { ApiError } from "@/lib/api/errors";
import { formatVnd } from "@/lib/format";
import type { Order } from "@/lib/models/order";

const HOLD_MS = 15 * 60 * 1000;
const button = "min-h-10 rounded-tile border border-line bg-shell px-3 text-sm font-medium hover:bg-mist disabled:opacity-60";
const input = "min-h-10 w-full rounded-tile border border-line bg-shell px-3 text-sm";

/**
 * "Công cụ mô phỏng": drives what a real shop, gateway and clock would do, against the mock adapter only.
 * Renders nothing against a real API or in a production build.
 */
export function SimulationPanel({ order }: { order: Order }) {
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [carrier, setCarrier] = useState("");
  const [trackingCode, setTrackingCode] = useState("");
  const [estimatedDelivery, setEstimatedDelivery] = useState("");
  const [cancelReason, setCancelReason] = useState("");
  const refundable = refundableAmount(order);
  const [partial, setPartial] = useState("");

  if (!simulationToolsEnabled()) return null;

  async function run(label: string, action: () => Promise<unknown>) {
    setBusy(true);
    try {
      await action();
      setMessage(`Đã thực hiện: ${label}.`);
    } catch (e) {
      setMessage(e instanceof ApiError ? e.message : "Không thực hiện được thao tác.");
    } finally {
      setBusy(false);
    }
  }

  const { status, payment, code } = order;
  const partialAmount = Number(partial) || Math.max(1000, Math.floor(refundable / 2 / 1000) * 1000);
  const onShip = (e: FormEvent) => {
    e.preventDefault();
    void run("chuyển sang Đang giao hàng", () => advanceOrder(code, "SHIPPED", { carrier, trackingCode, estimatedDelivery }));
  };

  return (
    <details className="mx-auto mt-2 max-w-7xl px-3 pb-10 md:px-8" data-testid="simulation-panel">
      <summary className="cursor-pointer rounded-tile border-2 border-dashed border-marigold bg-marigold-soft px-4 py-3 text-sm font-semibold">
        Công cụ mô phỏng <span className="font-normal text-ink-soft">(chỉ dùng khi thử nghiệm)</span>
      </summary>
      <div className="mt-3 space-y-4 rounded-slot border-2 border-dashed border-marigold bg-shell p-4">
        <div className="flex flex-wrap gap-2">
          <button type="button" disabled={busy} className={button} onClick={() => void run("tua nhanh 15 phút", () => fastForward(HOLD_MS))}>
            Tua nhanh 15 phút
          </button>
          {status === "EXPIRED" && payment.method === "MOCK_PAYMENT" && (
            <button type="button" disabled={busy} className={button} onClick={() => void run("gửi giao dịch thành công đến muộn", () => reportPaymentResult(code, "success"))}>
              Gửi giao dịch thành công đến muộn
            </button>
          )}
          {payment.method === "COD" && payment.status === "PENDING" && (status === "SHIPPED" || status === "COMPLETED") && (
            <button type="button" disabled={busy} className={button} onClick={() => void run("xác nhận đã thu tiền COD", () => markCodPaid(code))}>
              Xác nhận đã thu tiền COD
            </button>
          )}
        </div>

        {(status === "CONFIRMED" || status === "PROCESSING" || status === "SHIPPED") && (
          <fieldset className="space-y-3">
            <legend className="text-sm font-semibold">Cửa hàng xử lý đơn</legend>
            {status === "CONFIRMED" && (
              <button type="button" disabled={busy} className={button} onClick={() => void run("chuyển sang Đang xử lý", () => advanceOrder(code, "PROCESSING"))}>
                Chuyển sang Đang xử lý
              </button>
            )}
            {status === "PROCESSING" && (
              <form onSubmit={onShip} className="grid gap-3 sm:grid-cols-3">
                <label className="text-xs text-ink-soft">
                  Đơn vị vận chuyển (không bắt buộc)
                  <input value={carrier} onChange={(e) => setCarrier(e.target.value)} className={input} />
                </label>
                <label className="text-xs text-ink-soft">
                  Mã vận đơn (không bắt buộc)
                  <input value={trackingCode} onChange={(e) => setTrackingCode(e.target.value)} className={input} />
                </label>
                <label className="text-xs text-ink-soft">
                  Ngày giao dự kiến (không bắt buộc)
                  <input type="date" value={estimatedDelivery} onChange={(e) => setEstimatedDelivery(e.target.value)} className={input} />
                </label>
                <div className="sm:col-span-3">
                  <button type="submit" disabled={busy} className={button}>
                    Chuyển sang Đang giao hàng
                  </button>
                </div>
              </form>
            )}
            {status === "SHIPPED" && (
              <button type="button" disabled={busy} className={button} onClick={() => void run("chuyển sang Đã hoàn thành", () => advanceOrder(code, "COMPLETED"))}>
                Chuyển sang Đã hoàn thành
              </button>
            )}
            {(status === "CONFIRMED" || status === "PROCESSING") && (
              <div className="flex flex-wrap items-end gap-2">
                <label className="text-xs text-ink-soft">
                  Lý do hủy (không bắt buộc)
                  <input value={cancelReason} onChange={(e) => setCancelReason(e.target.value)} className={`${input} sm:w-64`} />
                </label>
                <button type="button" disabled={busy} className={button} onClick={() => void run("cửa hàng hủy đơn", () => advanceOrder(code, "CANCELLED", { reason: cancelReason }))}>
                  Cửa hàng hủy đơn
                </button>
              </div>
            )}
          </fieldset>
        )}

        {refundable > 0 && (
          <fieldset className="flex flex-wrap items-end gap-2">
            <legend className="mb-1 text-sm font-semibold">Hoàn tiền (còn có thể hoàn {formatVnd(refundable)})</legend>
            <button type="button" disabled={busy} className={button} onClick={() => void run("hoàn tiền toàn bộ", () => refundOrder(code, refundable, "Hoàn tiền toàn bộ (mô phỏng)"))}>
              Hoàn tiền toàn bộ
            </button>
            <label className="text-xs text-ink-soft">
              Số tiền hoàn một phần (₫)
              <input type="number" min={1} step={1000} value={partial} placeholder={String(partialAmount)} onChange={(e) => setPartial(e.target.value)} className={`${input} sm:w-44`} />
            </label>
            <button type="button" disabled={busy} className={button} onClick={() => void run("hoàn tiền một phần", () => refundOrder(code, partialAmount, "Hoàn tiền một phần (mô phỏng)"))}>
              Hoàn tiền một phần
            </button>
          </fieldset>
        )}

        <p role="status" aria-live="polite" className="min-h-5 text-sm text-ink-soft">
          {message}
        </p>
      </div>
    </details>
  );
}
