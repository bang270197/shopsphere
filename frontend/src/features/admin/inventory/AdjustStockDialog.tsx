"use client";

import { useState, type FormEvent, type ReactNode } from "react";
import { Dialog } from "@/components/Dialog";
import { AreaField } from "../products/fields";
import { TextField } from "@/features/identity/FormField";
import { adjustStock, isCommerceError } from "@/lib/api";
import { ApiError } from "@/lib/api/errors";
import { ADJUST_REASONS, NOTE_MAX, checkAdjustment } from "@/lib/api/stockRules";
import { INVENTORY_ADMIN, STOCK_REASON_LABEL } from "@/lib/labels/admin";
import type { AdminInventoryRow, StockAdjustMode, StockAdjustReason, StockAdjustmentResult, StockFieldErrors } from "@/lib/models/admin";
import { OptionChips } from "./SkuIdentity";

const T = INVENTORY_ADMIN.dialog;
const quiet = "min-h-11 rounded-tile border-2 border-line px-5 text-sm font-semibold hover:bg-mist";
const primary = "min-h-11 rounded-tile bg-lagoon px-6 text-sm font-semibold text-shell hover:bg-lagoon-deep disabled:cursor-wait disabled:opacity-70";
const choice = "flex min-h-11 cursor-pointer items-center gap-2 rounded-tile border-2 border-line px-3 text-sm font-semibold has-[:checked]:border-lagoon has-[:checked]:bg-lagoon-soft has-[:focus-visible]:outline has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-lagoon";

function Figure({ label, value, tone = "" }: { label: string; value: number; tone?: string }) {
  return (
    <div className="rounded-tile bg-mist px-3 py-2">
      <dt className="text-xs text-ink-soft">{label}</dt>
      <dd className={`font-display text-xl font-bold tabular-nums ${tone}`}>{value.toLocaleString("vi-VN")}</dd>
    </div>
  );
}

function Choice({ name, value, checked, onChange, children }: { name: string; value: string; checked: boolean; onChange: () => void; children: ReactNode }) {
  return (
    <label className={choice}>
      <input type="radio" name={name} value={value} checked={checked} onChange={onChange} className="size-4 accent-lagoon" />
      <span>{children}</span>
    </label>
  );
}

function FieldError({ id, children }: { id: string; children: ReactNode }) {
  return (
    <p id={id} className="mt-1 flex gap-1.5 text-xs font-medium text-sale-deep">
      <span aria-hidden="true" className="mt-px grid size-4 shrink-0 place-items-center rounded-full bg-sale font-bold leading-none text-shell">
        !
      </span>
      <span>{children}</span>
    </p>
  );
}

/**
 * Updates one SKU's on-hand: set it to a counted number, or add/remove units; a reason is required. The same pure rule as
 * the adapter (`checkAdjustment`) previews the result and says "Không thể giảm dưới số lượng đang giữ chỗ (N)" before saving;
 * the adapter stays the authority and its typed errors land on the right field.
 */
export function AdjustStockDialog({ row, onClose, onSaved }: { row: AdminInventoryRow; onClose: () => void; onSaved: (result: StockAdjustmentResult) => void }) {
  const [mode, setMode] = useState<StockAdjustMode>("SET");
  const [setValue, setSetValue] = useState(String(row.onHand));
  const [direction, setDirection] = useState<"add" | "remove">("add");
  const [amount, setAmount] = useState("");
  const [reason, setReason] = useState<StockAdjustReason | "">("");
  const [note, setNote] = useState("");
  const [touched, setTouched] = useState(false);
  const [busy, setBusy] = useState(false);
  const [server, setServer] = useState<StockFieldErrors["fields"]>({});
  const [formError, setFormError] = useState<string | null>(null);

  const raw = mode === "SET" ? setValue : amount;
  const parsed = raw.trim() === "" ? Number.NaN : Number(raw.trim());
  const quantity = mode === "SET" ? parsed : direction === "remove" ? -parsed : parsed;
  const live = checkAdjustment(row.onHand, row.reserved, { mode, quantity, reason: reason as StockAdjustReason, note });
  // The quantity is judged on its own (any valid reason), so the preview and its message appear before a reason is chosen.
  const quantityOnly = checkAdjustment(row.onHand, row.reserved, { mode, quantity, reason: "OTHER" });
  const liveQuantityError = touched || server.quantity ? (quantityOnly.ok ? undefined : quantityOnly.fields.quantity) : undefined;
  const quantityError = server.quantity ?? liveQuantityError;
  const after = quantityOnly.ok ? quantityOnly.after : undefined;

  const edit = (apply: () => void) => {
    apply();
    setTouched(true);
    setServer({});
    setFormError(null);
  };

  async function submit(event: FormEvent) {
    event.preventDefault();
    setTouched(true);
    if (!live.ok) {
      setServer(live.fields);
      return;
    }
    setBusy(true);
    setServer({});
    setFormError(null);
    try {
      onSaved(await adjustStock({ sku: row.sku, mode, quantity, reason: reason as StockAdjustReason, ...(note.trim() ? { note } : {}) }));
      onClose();
    } catch (error) {
      setBusy(false);
      if (isCommerceError(error, "BELOW_RESERVED")) setServer({ quantity: error.message });
      else if (isCommerceError(error, "VALIDATION_FAILED")) setServer((error.details as StockFieldErrors | undefined)?.fields ?? {});
      else if (isCommerceError(error, "FORBIDDEN")) setFormError(T.forbidden);
      else setFormError(error instanceof ApiError ? error.message : T.unknownError);
    }
  }

  const reasonError = server.reason ?? (touched && !live.ok ? live.fields.reason : undefined);
  const noteError = server.note ?? (touched && !live.ok ? live.fields.note : undefined);

  return (
    <Dialog open onClose={onClose} title={T.title(row.productName)}>
      <form onSubmit={(e) => void submit(e)} noValidate className="space-y-4">
        <div>
          <p className="text-sm text-ink-soft">
            SKU <span className="font-semibold text-ink">{row.sku}</span>
          </p>
          <OptionChips options={row.options} />
        </div>

        <dl aria-label={T.current} className="grid grid-cols-3 gap-2" data-testid="current-figures">
          <Figure label={T.onHand} value={row.onHand} />
          <Figure label={T.reserved} value={row.reserved} tone={row.reserved > 0 ? "text-amber-deep" : ""} />
          <Figure label={T.available} value={row.available} />
        </dl>

        <fieldset>
          <legend className="text-sm font-semibold">{T.mode}</legend>
          <div className="mt-1 grid gap-2 sm:grid-cols-2">
            <Choice name="adjust-mode" value="SET" checked={mode === "SET"} onChange={() => edit(() => setMode("SET"))}>
              {T.modeSet}
            </Choice>
            <Choice name="adjust-mode" value="DELTA" checked={mode === "DELTA"} onChange={() => edit(() => setMode("DELTA"))}>
              {T.modeDelta}
            </Choice>
          </div>
          <p className="mt-1 text-xs text-ink-soft">{mode === "SET" ? T.modeSetNote : T.modeDeltaNote}</p>
        </fieldset>

        {mode === "SET" ? (
          <TextField
            id="adjust-quantity"
            label={T.newOnHand}
            type="number"
            inputMode="numeric"
            min={0}
            step={1}
            autoComplete="off"
            value={setValue}
            onChange={(e) => edit(() => setSetValue(e.target.value))}
            error={quantityError}
          />
        ) : (
          <div className="grid gap-3 sm:grid-cols-[auto_minmax(0,1fr)] sm:items-start">
            <fieldset>
              <legend className="text-sm font-semibold">{T.direction}</legend>
              <div className="mt-1 flex gap-2">
                <Choice name="adjust-direction" value="add" checked={direction === "add"} onChange={() => edit(() => setDirection("add"))}>
                  {T.add}
                </Choice>
                <Choice name="adjust-direction" value="remove" checked={direction === "remove"} onChange={() => edit(() => setDirection("remove"))}>
                  {T.remove}
                </Choice>
              </div>
            </fieldset>
            <TextField
              id="adjust-quantity"
              label={T.amount}
              type="number"
              inputMode="numeric"
              min={1}
              step={1}
              autoComplete="off"
              value={amount}
              onChange={(e) => edit(() => setAmount(e.target.value))}
              error={quantityError}
            />
          </div>
        )}

        <p aria-live="polite" className={`rounded-tile px-3 py-2 text-sm ${after !== undefined ? "bg-lagoon-soft text-lagoon-deep" : "bg-mist text-ink-soft"}`} data-testid="adjust-preview">
          {after !== undefined ? `${T.after}: ${T.afterLine(row.onHand, after, Math.max(0, after - row.reserved))}` : row.reserved > 0 ? T.belowReservedHint(row.reserved) : `${T.after}: —`}
        </p>

        <fieldset aria-describedby={reasonError ? "adjust-reason-error" : undefined}>
          <legend className="text-sm font-semibold">
            {T.reason} <span className="font-normal text-ink-soft">({T.reasonRequired})</span>
          </legend>
          <div className="mt-1 grid grid-cols-2 gap-2">
            {ADJUST_REASONS.map((value) => (
              <Choice key={value} name="adjust-reason" value={value} checked={reason === value} onChange={() => edit(() => setReason(value))}>
                {STOCK_REASON_LABEL[value]}
              </Choice>
            ))}
          </div>
          {reasonError && <FieldError id="adjust-reason-error">{reasonError}</FieldError>}
        </fieldset>

        <AreaField
          id="adjust-note"
          label={`${T.note} (${T.noteOptional})`}
          rows={2}
          maxLength={NOTE_MAX + 50}
          placeholder={T.notePlaceholder}
          value={note}
          onChange={(e) => edit(() => setNote(e.target.value))}
          error={noteError}
          hint={T.noteCount(note.length, NOTE_MAX)}
        />

        {formError && (
          <p role="alert" className="rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep">
            {formError}
          </p>
        )}
        <div className="flex flex-col-reverse gap-3 md:flex-row md:justify-end">
          <button type="button" onClick={onClose} className={quiet}>
            {T.cancel}
          </button>
          <button type="submit" disabled={busy} className={primary}>
            {busy ? T.busy : T.save}
          </button>
        </div>
      </form>
    </Dialog>
  );
}
