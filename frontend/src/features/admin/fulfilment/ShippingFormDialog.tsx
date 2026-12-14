"use client";

import { useId, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Dialog } from "@/components/Dialog";
import { confirmHandover, isCommerceError, updateShippingInfo } from "@/lib/api";
import { checkShipping, CARRIER_MAX, SHIPPING_NOTE_MAX, storeDay, TRACKING_MAX } from "@/lib/api/fulfilmentRules";
import { currentTime } from "@/lib/api/transaction";
import { FULFILMENT_ADMIN, SIMULATED_SHIPPING_NOTICE } from "@/lib/labels/fulfilment";
import { ORDER_STATUS_LABEL } from "@/lib/labels/vi";
import { OTHER_CARRIER, OTHER_CARRIER_LABEL, SIMULATED_CARRIERS } from "@/lib/mock/carriers";
import type { ShippingFieldErrors } from "@/lib/models/admin";
import type { IllegalTransitionDetails, Order } from "@/lib/models/order";

const T = FULFILMENT_ADMIN.form;
const field = "mt-1 block min-h-11 w-full rounded-tile border-2 border-line bg-shell px-3 text-sm focus:border-lagoon aria-[invalid=true]:border-sale";

type Fields = ShippingFieldErrors["fields"];

interface Props {
  /** `handover`: PROCESSING to SHIPPED. `edit`: change the shipping information of a SHIPPED order. */
  mode: "handover" | "edit";
  /** The order as the screen showed it when the dialog opened: its status is what the adapter checks against. */
  order: Order;
  onClose: () => void;
  onDone: (order: Order, changed: boolean) => void;
  /** The adapter refused because the order moved on: the board re-reads. */
  onRefused: () => void;
}

function Field({ id, label, hint, error, extra, children }: { id: string; label: string; hint?: string; error?: string; extra?: ReactNode; children: ReactNode }) {
  return (
    <div>
      <label htmlFor={id} className="flex items-baseline justify-between gap-3 text-sm font-semibold">
        <span>{label}</span>
        {extra}
      </label>
      {children}
      {hint && !error && <p className="mt-1 text-xs text-ink-soft">{hint}</p>}
      {error && (
        <p role="alert" id={`${id}-error`} className="mt-1.5 text-sm font-medium text-sale-deep">
          {error}
        </p>
      )}
    </div>
  );
}

/**
 * The simulated shipping form (ticket 0022): carrier from a fixed list of fictional carriers or free text under "Khác", the tracking
 * code (required), an estimated date (optional, not in the past) and an internal note. Everything is stored as typed; nothing is
 * suggested or generated. Used for the handover and for editing the information while the order is shipped.
 */
export function ShippingFormDialog({ mode, order, onClose, onDone, onRefused }: Props) {
  const uid = useId();
  const first = useRef<HTMLSelectElement>(null);
  const stored = order.shipping;
  const storedCarrier = mode === "edit" ? (stored?.carrier ?? "") : "";
  const known = SIMULATED_CARRIERS.includes(storedCarrier);
  const [carrierSel, setCarrierSel] = useState<string>(known ? storedCarrier : storedCarrier ? OTHER_CARRIER : "");
  const [carrierOther, setCarrierOther] = useState(known ? "" : storedCarrier);
  const [tracking, setTracking] = useState(mode === "edit" ? (stored?.trackingCode ?? "") : "");
  const [date, setDate] = useState(mode === "edit" ? (stored?.estimatedDelivery ?? "") : "");
  const [note, setNote] = useState(mode === "edit" ? (stored?.note ?? "") : "");
  const [errors, setErrors] = useState<Fields>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [refused, setRefused] = useState(false);
  const [busy, setBusy] = useState(false);
  const today = storeDay(currentTime());

  const carrier = carrierSel === OTHER_CARRIER ? carrierOther : carrierSel;

  async function submit(event: FormEvent) {
    event.preventDefault();
    const input = { carrier, trackingCode: tracking, estimatedDelivery: date, note };
    const checked = checkShipping(input, today, mode === "edit" ? stored?.estimatedDelivery : undefined);
    if ("errors" in checked) {
      setErrors(checked.errors);
      return;
    }
    setBusy(true);
    setErrors({});
    setFormError(null);
    try {
      const before = order.activity?.length ?? 0;
      const saved = mode === "handover" ? await confirmHandover(order.code, input, order.status) : await updateShippingInfo(order.code, input, order.status);
      onClose();
      onDone(saved, mode === "handover" || (saved.activity?.length ?? 0) > before);
    } catch (e) {
      if (isCommerceError(e, "ILLEGAL_TRANSITION")) {
        const from = (e.details as IllegalTransitionDetails | undefined)?.from;
        setFormError(FULFILMENT_ADMIN.refused(from ? ORDER_STATUS_LABEL[from] : ""));
        setRefused(true);
        onRefused();
      } else if (isCommerceError(e, "VALIDATION_FAILED")) {
        setErrors((e.details as ShippingFieldErrors | undefined)?.fields ?? {});
      } else if (isCommerceError(e, "FORBIDDEN")) {
        setFormError(FULFILMENT_ADMIN.forbidden);
      } else {
        setFormError(FULFILMENT_ADMIN.unknown);
      }
    } finally {
      setBusy(false);
    }
  }

  const id = (name: string) => `${uid}-${name}`;
  const invalid = (key: keyof Fields) => (errors[key] ? true : undefined);
  const describedBy = (key: keyof Fields) => (errors[key] ? `${id(key)}-error` : undefined);

  return (
    <Dialog open onClose={onClose} title={mode === "handover" ? T.handoverTitle(order.code) : T.editTitle(order.code)} initialFocus={first}>
      <form onSubmit={submit} noValidate>
        {!refused && (
          <>
            <p data-testid="simulated-notice" className="rounded-tile border-2 border-dashed border-marigold bg-marigold-soft px-3 py-2 text-sm font-semibold text-amber-deep">
              {SIMULATED_SHIPPING_NOTICE}
            </p>
            <p className="mt-3 text-sm leading-6 text-ink-soft">{mode === "handover" ? T.handoverIntro : T.editIntro}</p>

            <div className="mt-4 space-y-4">
              <Field id={id("carrier")} label={T.carrier} error={errors.carrier} extra={<span className="text-xs font-normal text-ink-soft">{T.required}</span>}>
                <select
                  ref={first}
                  id={id("carrier")}
                  value={carrierSel}
                  onChange={(e) => setCarrierSel(e.target.value)}
                  aria-invalid={invalid("carrier")}
                  aria-describedby={carrierSel === OTHER_CARRIER ? undefined : describedBy("carrier")}
                  className={field}
                >
                  <option value="">{T.carrierPlaceholder}</option>
                  {SIMULATED_CARRIERS.map((name) => (
                    <option key={name} value={name}>
                      {name}
                    </option>
                  ))}
                  <option value={OTHER_CARRIER}>{OTHER_CARRIER_LABEL}</option>
                </select>
                {carrierSel === OTHER_CARRIER && (
                  <input
                    type="text"
                    value={carrierOther}
                    onChange={(e) => setCarrierOther(e.target.value)}
                    maxLength={CARRIER_MAX}
                    aria-label={T.carrierOther}
                    placeholder={T.carrierOther}
                    aria-invalid={invalid("carrier")}
                    aria-describedby={describedBy("carrier")}
                    className={field}
                  />
                )}
              </Field>

              <Field id={id("trackingCode")} label={T.tracking} hint={T.trackingHint} error={errors.trackingCode} extra={<span className="text-xs font-normal text-ink-soft">{T.required}</span>}>
                <input
                  id={id("trackingCode")}
                  type="text"
                  value={tracking}
                  onChange={(e) => setTracking(e.target.value)}
                  maxLength={TRACKING_MAX}
                  autoComplete="off"
                  aria-invalid={invalid("trackingCode")}
                  aria-describedby={describedBy("trackingCode")}
                  className={`${field} font-mono tracking-wide`}
                />
              </Field>

              <Field id={id("estimatedDelivery")} label={T.estimate} hint={T.estimateHint} error={errors.estimatedDelivery} extra={<span className="text-xs font-normal text-ink-soft">{T.optional}</span>}>
                <input
                  id={id("estimatedDelivery")}
                  type="date"
                  value={date}
                  min={today}
                  onChange={(e) => setDate(e.target.value)}
                  aria-invalid={invalid("estimatedDelivery")}
                  aria-describedby={describedBy("estimatedDelivery")}
                  className={field}
                />
              </Field>

              <Field
                id={id("note")}
                label={T.note}
                hint={T.noteHint}
                error={errors.note}
                extra={<span className="text-xs font-normal tabular-nums text-ink-soft">{T.count(note.length, SHIPPING_NOTE_MAX)}</span>}
              >
                <textarea
                  id={id("note")}
                  value={note}
                  onChange={(e) => setNote(e.target.value)}
                  maxLength={SHIPPING_NOTE_MAX}
                  rows={2}
                  aria-invalid={invalid("note")}
                  aria-describedby={describedBy("note")}
                  className="mt-1 block w-full rounded-tile border-2 border-line bg-shell px-3 py-2 text-sm focus:border-lagoon aria-[invalid=true]:border-sale"
                />
              </Field>
            </div>
          </>
        )}
        {formError && (
          <p role="alert" className="mt-4 rounded-tile bg-sale-soft px-3 py-2 text-sm text-sale-deep">
            {formError}
          </p>
        )}
        <div className="mt-5 flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
          <button type="button" onClick={onClose} className="min-h-11 rounded-tile border-2 border-line bg-shell px-5 text-sm font-semibold hover:bg-mist">
            {refused ? T.close : T.later}
          </button>
          {!refused && (
            <button type="submit" disabled={busy} className="min-h-11 rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:opacity-60">
              {busy ? T.busy : mode === "handover" ? T.submitHandover : T.submitEdit}
            </button>
          )}
        </div>
      </form>
    </Dialog>
  );
}
