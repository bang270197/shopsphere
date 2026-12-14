"use client";

import { useRef, useState } from "react";
import { Dialog } from "@/components/Dialog";
import { cancelOrderAsStaff, isCommerceError } from "@/lib/api";
import { refundableAmount } from "@/lib/api/orderEngine";
import { formatVnd } from "@/lib/format";
import { ORDER_ADMIN, STAFF_CANCEL_NOTE_MAX, STAFF_CANCEL_REASON_LABEL } from "@/lib/labels/admin";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import type { StaffCancelFieldErrors, StaffCancelReason } from "@/lib/models/admin";
import type { IllegalTransitionDetails, Order } from "@/lib/models/order";

const T = ORDER_ADMIN.cancelDialog;
const REASONS = Object.keys(STAFF_CANCEL_REASON_LABEL) as StaffCancelReason[];

interface Props {
  /** The order as the screen showed it when the dialog opened: its status is what the adapter checks against. */
  order: Order;
  onClose: () => void;
  onCancelled: (order: Order) => void;
  /** The adapter refused because the order changed meanwhile: the page re-reads it. */
  onRefused: () => void;
}

/**
 * Staff cancel: says what happens (hold released, a paid order is refunded in full, simulated), requires a reason
 * (a note too for "Lý do khác") and calls the adapter, which owns the rules. A stale order is explained, not cancelled.
 */
export function StaffCancelDialog({ order, onClose, onCancelled, onRefused }: Props) {
  const keep = useRef<HTMLButtonElement>(null);
  const [reason, setReason] = useState<StaffCancelReason | null>(null);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [fields, setFields] = useState<StaffCancelFieldErrors["fields"]>({});
  const [error, setError] = useState<string | null>(null);
  const [refused, setRefused] = useState(false);
  const refund = refundableAmount(order);

  async function confirm() {
    if (!reason) {
      setFields({ reason: "Vui lòng chọn lý do hủy đơn." });
      return;
    }
    if (reason === "OTHER" && !note.trim()) {
      setFields({ note: "Vui lòng ghi rõ lý do." });
      return;
    }
    setBusy(true);
    setError(null);
    setFields({});
    try {
      const cancelled = await cancelOrderAsStaff(order.code, { reason, note: note.trim() || undefined, expectedStatus: order.status });
      onClose();
      onCancelled(cancelled);
    } catch (e) {
      if (isCommerceError(e, "ILLEGAL_TRANSITION")) {
        const from = (e.details as IllegalTransitionDetails | undefined)?.from;
        setError(T.stale(from ? ORDER_STATUS_LABEL[from] : ""));
        setRefused(true);
        onRefused();
      } else if (isCommerceError(e, "VALIDATION_FAILED")) {
        setFields((e.details as StaffCancelFieldErrors | undefined)?.fields ?? {});
      } else if (isCommerceError(e, "FORBIDDEN")) {
        setError(T.forbidden);
      } else {
        setError(T.unknown);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} title={T.title(order.code)} initialFocus={keep}>
      {!refused && (
        <>
          <ul className="space-y-1.5 text-sm leading-6">
            {order.reservation === "HELD" && <li>{T.releases}</li>}
            {refund > 0 && <li className="font-medium">{T.refund(formatVnd(refund))}</li>}
            <li className="text-ink-soft">{T.customerSees}</li>
          </ul>
          <fieldset className="mt-4">
            <legend className="text-sm font-semibold">
              {T.reason} <span className="font-normal text-ink-soft">({T.required})</span>
            </legend>
            <div className="mt-2 grid gap-2 sm:grid-cols-2">
              {REASONS.map((key) => (
                <label
                  key={key}
                  className={`flex min-h-11 cursor-pointer items-center gap-2.5 rounded-tile border-2 px-3 text-sm font-medium has-[:focus-visible]:outline has-[:focus-visible]:outline-[3px] has-[:focus-visible]:outline-lagoon ${reason === key ? "border-lagoon bg-lagoon-soft text-lagoon-deep" : "border-line hover:border-lagoon"}`}
                >
                  <input
                    type="radio"
                    name="staff-cancel-reason"
                    value={key}
                    checked={reason === key}
                    onChange={() => {
                      setReason(key);
                      setFields({});
                    }}
                    className="size-4 accent-lagoon"
                  />
                  {STAFF_CANCEL_REASON_LABEL[key]}
                </label>
              ))}
            </div>
            {fields.reason && (
              <p role="alert" className="mt-2 text-sm font-medium text-sale-deep">
                {fields.reason}
              </p>
            )}
          </fieldset>
          <div className="mt-3">
            <label htmlFor="staff-cancel-note" className="flex items-baseline justify-between gap-3 text-sm font-medium">
              <span>{reason === "OTHER" ? T.noteRequired : T.noteOptional}</span>
              <span className="text-xs font-normal tabular-nums text-ink-soft">{T.noteCount(note.length, STAFF_CANCEL_NOTE_MAX)}</span>
            </label>
            <textarea
              id="staff-cancel-note"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              maxLength={STAFF_CANCEL_NOTE_MAX}
              rows={3}
              aria-invalid={fields.note ? true : undefined}
              className="mt-1 block w-full rounded-tile border-2 border-line bg-shell px-3 py-2 text-sm focus:border-lagoon"
            />
            {fields.note && (
              <p role="alert" className="mt-1.5 text-sm font-medium text-sale-deep">
                {fields.note}
              </p>
            )}
          </div>
        </>
      )}
      {error && (
        <p role="alert" className="mt-3 rounded-tile bg-sale-soft px-3 py-2 text-sm text-sale-deep">
          {error}
        </p>
      )}
      <div className="mt-5 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
        <button ref={keep} type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line bg-shell px-5 text-sm font-semibold hover:bg-mist">
          {refused ? T.close : T.keep}
        </button>
        {!refused && (
          <button type="button" onClick={confirm} disabled={busy} className="min-h-11 rounded-tile bg-sale px-5 text-sm font-semibold text-shell hover:bg-sale-deep disabled:opacity-60">
            {busy ? T.busy : T.confirm}
          </button>
        )}
      </div>
    </Dialog>
  );
}
