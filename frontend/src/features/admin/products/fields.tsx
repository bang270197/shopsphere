"use client";

import type { InputHTMLAttributes, ReactNode, TextareaHTMLAttributes } from "react";
import { TextField } from "@/features/identity/FormField";
import { formatVnd } from "@/lib/format";
import { parseMoney } from "./productForm";

/** Form pieces of the product screens (ticket 0019): sections, a text area and a money box with a live preview. */

const control =
  "mt-1 block min-h-11 w-full rounded-tile border-2 border-line bg-shell px-3 py-2 text-base placeholder:text-ink-soft/70 focus:border-lagoon aria-[invalid=true]:border-sale read-only:bg-mist read-only:text-ink-soft";

export function FormSection({ id, title, lead, children }: { id: string; title: string; lead?: ReactNode; children: ReactNode }) {
  return (
    <section aria-labelledby={id} className="rounded-slot bg-shell p-4 ring-1 ring-line md:p-5">
      <h2 id={id} className="font-display text-lg font-bold tracking-tight">
        {title}
      </h2>
      {lead && <p className="mt-1 max-w-[70ch] text-sm leading-6 text-ink-soft">{lead}</p>}
      <div className="mt-4 space-y-4">{children}</div>
    </section>
  );
}

/** A problem that belongs to a whole section (no images, a bad variant structure); it takes focus when the form is submitted. */
export function SectionError({ children }: { children: ReactNode }) {
  return (
    <p data-section-error tabIndex={-1} role="alert" className="flex gap-1.5 rounded-tile bg-sale-soft px-3 py-2 text-sm font-medium text-sale-deep outline-offset-2">
      <span aria-hidden="true" className="mt-px grid size-4 shrink-0 place-items-center rounded-full bg-sale text-xs font-bold leading-none text-shell">
        !
      </span>
      <span>{children}</span>
    </p>
  );
}

export function AreaField({ id, label, error, hint, ...rest }: { id: string; label: string; error?: string; hint?: ReactNode } & Omit<TextareaHTMLAttributes<HTMLTextAreaElement>, "id">) {
  const described = [hint ? `${id}-hint` : null, error ? `${id}-error` : null].filter(Boolean).join(" ") || undefined;
  return (
    <div>
      <label htmlFor={id} className="text-sm font-semibold">
        {label}
      </label>
      <textarea id={id} aria-invalid={error ? true : undefined} aria-describedby={described} className={`${control} leading-6`} {...rest} />
      {hint && (
        <p id={`${id}-hint`} className="mt-1 text-xs text-ink-soft">
          {hint}
        </p>
      )}
      {error && (
        <p id={`${id}-error`} className="mt-1 flex gap-1.5 text-xs font-medium text-sale-deep">
          <span aria-hidden="true" className="mt-px grid size-4 shrink-0 place-items-center rounded-full bg-sale font-bold leading-none text-shell">
            !
          </span>
          <span>{error}</span>
        </p>
      )}
    </div>
  );
}

/** Shows a money amount typed as digits in the way the storefront prints it: `1250000` reads `1.250.000₫`. */
export function MoneyPreview({ value }: { value: string }) {
  const amount = parseMoney(value);
  if (value.trim() === "" || !Number.isFinite(amount)) return null;
  return <span className="font-semibold text-ink">{formatVnd(amount)}</span>;
}

export function MoneyField({ id, label, value, onChange, error, hint, ...rest }: { id: string; label: string; value: string; onChange: (value: string) => void; error?: string; hint?: ReactNode } & Omit<InputHTMLAttributes<HTMLInputElement>, "id" | "value" | "onChange">) {
  return (
    <TextField
      id={id}
      label={label}
      inputMode="numeric"
      autoComplete="off"
      value={value}
      onChange={(e) => onChange(e.target.value)}
      error={error}
      hint={
        <>
          {hint}
          {value.trim() !== "" && Number.isFinite(parseMoney(value)) && (
            <span aria-live="polite" className="ml-1.5">
              <MoneyPreview value={value} />
            </span>
          )}
        </>
      }
      {...rest}
    />
  );
}
