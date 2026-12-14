"use client";

import { useRef, useState } from "react";
import { Dialog } from "@/components/Dialog";
import { isCommerceError, startOrderProcessing } from "@/lib/api";
import { ORDER_ADMIN } from "@/lib/labels/admin";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import type { IllegalTransitionDetails, Order } from "@/lib/models/order";

const T = ORDER_ADMIN;

interface Props {
  /** The order as the screen showed it when the dialog opened: its status is what the adapter checks against. */
  order: Order;
  onClose: () => void;
  onStarted: (order: Order) => void;
  /** The adapter refused because the order changed meanwhile: the page re-reads it. */
  onRefused: () => void;
}

/** Confirms "Bắt đầu xử lý" (`CONFIRMED` to `PROCESSING`), recorded against the signed-in staff member. */
export function StartProcessingDialog({ order, onClose, onStarted, onRefused }: Props) {
  const confirmRef = useRef<HTMLButtonElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [refused, setRefused] = useState(false);

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      const started = await startOrderProcessing(order.code, order.status);
      onClose();
      onStarted(started);
    } catch (e) {
      if (isCommerceError(e, "ILLEGAL_TRANSITION")) {
        const from = (e.details as IllegalTransitionDetails | undefined)?.from;
        setError(T.startStale(from ? ORDER_STATUS_LABEL[from] : ""));
        setRefused(true);
        onRefused();
      } else {
        setError(T.startUnknown);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} title={T.startDialog.title(order.code)} initialFocus={confirmRef}>
      {!refused && <p className="text-sm leading-6">{T.startDialog.body}</p>}
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
        <button type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line bg-shell px-5 text-sm font-semibold hover:bg-mist">
          {refused ? T.cancelDialog.close : T.startDialog.later}
        </button>
        {!refused && (
          <button ref={confirmRef} type="button" onClick={confirm} disabled={busy} className="min-h-11 rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:opacity-60">
            {busy ? T.startDialog.busy : T.startDialog.confirm}
          </button>
        )}
      </div>
    </Dialog>
  );
}
