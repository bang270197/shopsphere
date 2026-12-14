"use client";

import { useId, useRef, useState } from "react";
import { Dialog } from "@/components/Dialog";
import { completeDelivery, isCommerceError } from "@/lib/api";
import { formatVnd } from "@/lib/format";
import { FULFILMENT_ADMIN } from "@/lib/labels/fulfilment";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import type { ShippingFieldErrors } from "@/lib/models/admin";
import type { IllegalTransitionDetails, Order } from "@/lib/models/order";

const T = FULFILMENT_ADMIN.complete;

interface Props {
  /** The order as the screen showed it when the dialog opened: its status is what the adapter checks against. */
  order: Order;
  onClose: () => void;
  onDone: (order: Order, collectedCod: boolean) => void;
  onRefused: () => void;
}

/**
 * "Giao hàng thành công": `SHIPPED` to `COMPLETED`. A COD order whose payment is still pending requires ticking "Đã thu tiền COD";
 * the payment becomes `SUCCEEDED` together with the completion. Mock Payment orders just complete (their payment is untouched).
 */
export function CompleteDialog({ order, onClose, onDone, onRefused }: Props) {
  const tickId = useId();
  const first = useRef<HTMLInputElement>(null);
  const confirmRef = useRef<HTMLButtonElement>(null);
  const [tick, setTick] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [refused, setRefused] = useState(false);
  const [busy, setBusy] = useState(false);
  const collects = order.payment.method === "COD" && order.payment.status === "PENDING";

  async function confirm() {
    if (collects && !tick) {
      setFieldError(T.codRequired);
      return;
    }
    setBusy(true);
    setError(null);
    setFieldError(null);
    try {
      const done = await completeDelivery(order.code, { codCollected: tick }, order.status);
      onClose();
      onDone(done, collects);
    } catch (e) {
      if (isCommerceError(e, "ILLEGAL_TRANSITION")) {
        const from = (e.details as IllegalTransitionDetails | undefined)?.from;
        setError(FULFILMENT_ADMIN.refused(from ? ORDER_STATUS_LABEL[from] : ""));
        setRefused(true);
        onRefused();
      } else if (isCommerceError(e, "VALIDATION_FAILED")) {
        setFieldError((e.details as ShippingFieldErrors | undefined)?.fields.codCollected ?? T.codRequired);
      } else if (isCommerceError(e, "FORBIDDEN")) {
        setError(FULFILMENT_ADMIN.forbidden);
      } else {
        setError(FULFILMENT_ADMIN.unknown);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} title={T.title(order.code)} initialFocus={collects ? first : confirmRef}>
      {!refused && (
        <>
          <p className="text-sm leading-6">{T.body}</p>
          {collects ? (
            <div className="mt-4 rounded-tile border-2 border-marigold bg-marigold-soft p-3">
              <p className="text-sm font-semibold text-amber-deep">{T.cod(formatVnd(order.payment.amount))}</p>
              <label htmlFor={tickId} className="mt-2 flex min-h-11 cursor-pointer items-start gap-3 rounded-tile bg-shell p-3 text-sm font-semibold ring-1 ring-line has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon">
                <input
                  ref={first}
                  id={tickId}
                  type="checkbox"
                  checked={tick}
                  onChange={(e) => {
                    setTick(e.target.checked);
                    setFieldError(null);
                  }}
                  aria-invalid={fieldError ? true : undefined}
                  aria-describedby={fieldError ? `${tickId}-error` : undefined}
                  className="mt-0.5 size-5 accent-lagoon"
                />
                <span>
                  {T.codTick}
                  <span className="mt-0.5 block text-xs font-normal text-ink-soft">{T.codTickHint}</span>
                </span>
              </label>
              {fieldError && (
                <p role="alert" id={`${tickId}-error`} className="mt-2 text-sm font-medium text-sale-deep">
                  {fieldError}
                </p>
              )}
            </div>
          ) : (
            <p className="mt-3 text-sm text-ink-soft">{order.payment.method === "COD" ? T.paidAlready : T.online}</p>
          )}
        </>
      )}
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
        <button type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line bg-shell px-5 text-sm font-semibold hover:bg-mist">
          {refused ? T.close : T.later}
        </button>
        {!refused && (
          <button ref={confirmRef} type="button" onClick={confirm} disabled={busy} className="min-h-11 rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:opacity-60">
            {busy ? T.busy : T.confirm}
          </button>
        )}
      </div>
    </Dialog>
  );
}
