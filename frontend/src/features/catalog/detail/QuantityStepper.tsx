"use client";

import { clampQuantity, maxQuantity } from "./offer";

interface QuantityStepperProps {
  value: number;
  /** Units on hand for the current offer; the stepper never goes above it (or the per-line cap). */
  stock: number;
  onChange: (value: number) => void;
  /** Overrides the highest allowed quantity (the cart allows more than the product page). Still never above `stock`. */
  max?: number;
  /** Smaller touch targets for dense rows such as cart lines. */
  compact?: boolean;
  /** Accessible name of the group, e.g. to tell cart lines apart. */
  label?: string;
}

export function QuantityStepper({ value, stock, onChange, max: maxOverride, compact = false, label }: QuantityStepperProps) {
  const max = maxOverride === undefined ? maxQuantity(stock) : Math.max(0, Math.min(stock, maxOverride));
  const clamp = (v: number) => (maxOverride === undefined ? clampQuantity(v, stock) : Math.max(1, Math.min(Math.trunc(v), Math.max(1, max))));
  const disabled = max === 0;
  const button = `grid ${compact ? "size-10" : "size-11"} place-items-center text-lg font-semibold text-ink hover:bg-mist disabled:cursor-not-allowed disabled:text-ink-soft/40 disabled:hover:bg-transparent`;
  return (
    <div role="group" aria-label={label ?? "Số lượng"} className="inline-flex items-stretch overflow-hidden rounded-tile border-2 border-line bg-shell">
      <button type="button" aria-label="Giảm số lượng" disabled={disabled || value <= 1} onClick={() => onChange(clamp(value - 1))} className={button}>
        −
      </button>
      <input
        type="text"
        inputMode="numeric"
        pattern="[0-9]*"
        aria-label="Số lượng cần mua"
        disabled={disabled}
        value={disabled ? 0 : value}
        onChange={(e) => {
          const digits = e.target.value.replace(/\D/g, "");
          if (digits !== "") onChange(clamp(Number(digits)));
        }}
        className={`${compact ? "w-11" : "w-12"} border-x-2 border-line bg-transparent text-center text-base font-semibold disabled:text-ink-soft/50`}
      />
      <button type="button" aria-label="Tăng số lượng" disabled={disabled || value >= max} onClick={() => onChange(clamp(value + 1))} className={button}>
        +
      </button>
    </div>
  );
}
