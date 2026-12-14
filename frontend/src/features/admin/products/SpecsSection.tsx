"use client";

import { TextField } from "@/features/identity/FormField";
import { SPEC_LABEL_MAX, SPEC_ROWS_MAX, SPEC_VALUE_MAX } from "@/lib/api/productRules";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import { FormSection } from "./fields";
import { newKey } from "./productForm";
import { RowButtons, moveItem } from "./RowButtons";
import type { SectionProps } from "./sectionProps";

const T = PRODUCT_ADMIN.form;

export function SpecsSection({ state, edit, errors, canManage }: SectionProps) {
  const set = (key: string, patch: { label?: string; value?: string }, index: number) =>
    edit((s) => ({ ...s, specs: s.specs.map((row) => (row.key === key ? { ...row, ...patch } : row)) }), [`specs.${index}.label`, `specs.${index}.value`]);
  return (
    <FormSection id="section-specs" title={T.sections.specs} lead={T.specsLead}>
      {errors.specs && (
        <p role="alert" data-section-error tabIndex={-1} className="text-sm font-medium text-sale-deep">
          {errors.specs}
        </p>
      )}
      {state.specs.length === 0 && <p className="text-sm text-ink-soft">{T.specsEmpty}</p>}
      <ul className="space-y-3">
        {state.specs.map((row, i) => (
          <li key={row.key} className="grid gap-x-3 gap-y-1 sm:grid-cols-[minmax(0,2fr)_minmax(0,3fr)_auto] sm:items-start">
            <TextField id={`product-specs-${i}-label`} label={`${T.specLabel} ${i + 1}`} maxLength={SPEC_LABEL_MAX + 20} value={row.label} onChange={(e) => set(row.key, { label: e.target.value }, i)} error={errors[`specs.${i}.label`]} autoComplete="off" />
            <TextField id={`product-specs-${i}-value`} label={`${T.specValue} ${i + 1}`} maxLength={SPEC_VALUE_MAX + 20} value={row.value} onChange={(e) => set(row.key, { value: e.target.value }, i)} error={errors[`specs.${i}.value`]} autoComplete="off" />
            {canManage && (
              <div className="sm:mt-7">
                <RowButtons
                  index={i}
                  total={state.specs.length}
                  labels={{ up: T.specUp(i + 1), down: T.specDown(i + 1), remove: T.specRemove(i + 1) }}
                  onMove={(to) => edit((s) => ({ ...s, specs: moveItem(s.specs, i, to) }), ["specs"])}
                  onRemove={() => edit((s) => ({ ...s, specs: s.specs.filter((r) => r.key !== row.key) }), ["specs"])}
                />
              </div>
            )}
          </li>
        ))}
      </ul>
      {canManage && (
        <button type="button" disabled={state.specs.length >= SPEC_ROWS_MAX} onClick={() => edit((s) => ({ ...s, specs: [...s.specs, { key: newKey(), label: "", value: "" }] }), ["specs"])} className="min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist disabled:opacity-50">
          + {T.specAdd}
        </button>
      )}
    </FormSection>
  );
}
