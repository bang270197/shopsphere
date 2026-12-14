"use client";

import { useState, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes } from "react";

const control =
  "mt-1 block min-h-11 w-full rounded-tile border-2 border-line bg-shell px-3 text-base placeholder:text-ink-soft/70 focus:border-lagoon aria-[invalid=true]:border-sale read-only:bg-mist read-only:text-ink-soft";

interface FieldProps {
  id: string;
  label: string;
  error?: string;
  hint?: ReactNode;
}

function describedBy(id: string, error?: string, hint?: ReactNode): string | undefined {
  const ids = [hint ? `${id}-hint` : null, error ? `${id}-error` : null].filter(Boolean);
  return ids.length ? ids.join(" ") : undefined;
}

function Messages({ id, error, hint }: Pick<FieldProps, "id" | "error" | "hint">) {
  return (
    <>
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
    </>
  );
}

/** Label, input, hint and an error tied to the input by `aria-describedby`; the error also carries an icon and text, never colour alone. */
export function TextField({ id, label, error, hint, ...rest }: FieldProps & Omit<InputHTMLAttributes<HTMLInputElement>, "id">) {
  return (
    <div>
      <label htmlFor={id} className="text-sm font-semibold">
        {label}
      </label>
      <input id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy(id, error, hint)} className={control} {...rest} />
      <Messages id={id} error={error} hint={hint} />
    </div>
  );
}

/** A password input with a show/hide toggle. `extra` renders below the input (the strength hint). */
export function PasswordField({ id, label, error, hint, extra, ...rest }: FieldProps & { extra?: ReactNode } & Omit<InputHTMLAttributes<HTMLInputElement>, "id" | "type">) {
  const [shown, setShown] = useState(false);
  return (
    <div>
      <label htmlFor={id} className="text-sm font-semibold">
        {label}
      </label>
      <div className="relative">
        <input
          id={id}
          type={shown ? "text" : "password"}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy(id, error, hint)}
          className={`${control} pr-24`}
          {...rest}
        />
        <button
          type="button"
          onClick={() => setShown((s) => !s)}
          aria-pressed={shown}
          aria-controls={id}
          className="absolute right-1 top-2 grid h-9 place-items-center rounded-tile px-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft"
        >
          {shown ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
        </button>
      </div>
      {extra}
      <Messages id={id} error={error} hint={hint} />
    </div>
  );
}

export function SelectField({ id, label, error, hint, children, ...rest }: FieldProps & Omit<SelectHTMLAttributes<HTMLSelectElement>, "id">) {
  return (
    <div>
      <label htmlFor={id} className="text-sm font-semibold">
        {label}
      </label>
      <select id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy(id, error, hint)} className={control} {...rest}>
        {children}
      </select>
      <Messages id={id} error={error} hint={hint} />
    </div>
  );
}

export const primaryButton =
  "grid min-h-12 w-full place-items-center rounded-tile bg-lagoon px-6 text-base font-semibold text-shell hover:bg-lagoon-deep disabled:cursor-wait disabled:opacity-70 md:w-auto";
export const secondaryButton = "grid min-h-12 place-items-center rounded-tile border-2 border-line px-6 text-base font-semibold hover:bg-mist";

/** The red banner at the top of a form: one sentence saying what went wrong. */
export function FormAlert({ children, alertRef }: { children: ReactNode; alertRef?: React.RefObject<HTMLDivElement | null> }) {
  return (
    <div ref={alertRef} tabIndex={-1} role="alert" className="rounded-tile bg-sale-soft px-3.5 py-2.5 text-sm font-medium text-sale-deep outline-offset-2">
      {children}
    </div>
  );
}

/** Moves focus to the first field (by id, in page order) that has an error. */
export function focusFirstError(root: HTMLElement | null, order: readonly string[], errors: Record<string, string | undefined>, prefix: string) {
  const first = order.find((name) => errors[name]);
  if (first) root?.querySelector<HTMLElement>(`#${prefix}-${first}`)?.focus();
}
