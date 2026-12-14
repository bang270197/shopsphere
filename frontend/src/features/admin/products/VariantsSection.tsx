"use client";

import { useState } from "react";
import { CloseIcon } from "@/components/Icons";
import { TextField } from "@/features/identity/FormField";
import { formatVnd } from "@/lib/format";
import { OPTION_GROUPS_MAX, OPTION_NAME_MAX, OPTION_VALUE_MAX, SKU_MAX, VALUES_PER_GROUP_MAX } from "@/lib/api/productRules";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import { FormSection, SectionError } from "./fields";
import { addGroup, addValue, comboLabel, groupProblem, parseMoney, removeGroup, removeValue, structureLocked, updateGroup, valueInUse, type GroupDraft, type VariantRow } from "./productForm";
import type { SectionProps } from "./sectionProps";

const T = PRODUCT_ADMIN.form;

const cellInput =
  "block min-h-10 w-full rounded-tile border-2 border-line bg-shell px-2.5 text-sm placeholder:text-ink-soft/70 focus:border-lagoon aria-[invalid=true]:border-sale read-only:bg-mist read-only:text-ink-soft";

function ValueAdder({ group, disabled, onAdd }: { group: GroupDraft; disabled: boolean; onAdd: (value: string) => void }) {
  const [text, setText] = useState("");
  const full = group.values.length >= VALUES_PER_GROUP_MAX;
  const commit = () => {
    if (text.trim() === "") return;
    onAdd(text);
    setText("");
  };
  return (
    <div className="flex gap-2">
      <label className="sr-only" htmlFor={`value-${group.key}`}>
        {T.valueAdd}: {group.name || T.groupName}
      </label>
      <input
        id={`value-${group.key}`}
        value={text}
        maxLength={OPTION_VALUE_MAX + 10}
        disabled={disabled || full}
        onChange={(e) => setText(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Enter" || e.key === ",") {
            e.preventDefault();
            commit();
          }
        }}
        placeholder={T.valuePlaceholder}
        autoComplete="off"
        className={`${cellInput} min-w-0 flex-1`}
      />
      <button type="button" disabled={disabled || full || text.trim() === ""} onClick={commit} className="min-h-10 shrink-0 rounded-tile border border-line bg-shell px-3 text-sm font-semibold hover:bg-mist disabled:opacity-50">
        {T.valueAdd}
      </button>
    </div>
  );
}

function GroupEditor({ group, index, props, lockedRemove }: { group: GroupDraft; index: number; props: SectionProps; lockedRemove: boolean }) {
  const { state, edit, canManage } = props;
  return (
    <li className="rounded-tile border border-line bg-mist/40 p-3">
      <div className="flex items-start gap-3">
        <div className="min-w-0 flex-1">
          <TextField
            id={`group-name-${group.key}`}
            label={`${T.groupName} ${index + 1}`}
            value={group.name}
            maxLength={OPTION_NAME_MAX + 10}
            placeholder={T.groupNamePlaceholder}
            onChange={(e) => edit((s) => updateGroup(s, group.key, { name: e.target.value }), ["variants"])}
            autoComplete="off"
          />
        </div>
        {canManage && (
          <button
            type="button"
            disabled={lockedRemove}
            title={lockedRemove ? T.groupRemoveBlocked : undefined}
            aria-label={T.groupRemove(group.name)}
            onClick={() => edit((s) => removeGroup(s, group.key), ["variants"])}
            className="mt-7 grid size-10 shrink-0 place-items-center rounded-full text-ink-soft hover:bg-mist hover:text-sale disabled:opacity-30 disabled:hover:bg-transparent"
          >
            <CloseIcon className="size-4" />
          </button>
        )}
      </div>
      <p className="mt-3 text-sm font-semibold">{T.groupValues}</p>
      <ul className="mt-1.5 flex flex-wrap gap-2" aria-label={`${T.groupValues} ${group.name}`}>
        {group.values.map((value) => {
          const inUse = valueInUse(state, group.key, value);
          return (
            <li key={value} className="flex min-h-9 items-center gap-1 rounded-full bg-lagoon-soft py-1 pl-3 pr-1.5 text-sm font-medium text-lagoon-deep">
              {value}
              {canManage && (
                <button
                  type="button"
                  disabled={inUse}
                  title={inUse ? T.valueInUse : undefined}
                  aria-label={T.valueRemove(value)}
                  onClick={() => edit((s) => removeValue(s, group.key, value), ["variants"])}
                  className="grid size-6 place-items-center rounded-full hover:bg-shell disabled:opacity-40 disabled:hover:bg-transparent"
                >
                  <CloseIcon className="size-3.5" />
                </button>
              )}
            </li>
          );
        })}
      </ul>
      {canManage && (
        <div className="mt-2">
          <ValueAdder group={group} disabled={false} onAdd={(value) => edit((s) => addValue(s, group.key, value), ["variants"])} />
        </div>
      )}
    </li>
  );
}

function RowFields({ row, index, props }: { row: VariantRow; index: number; props: SectionProps }) {
  const { state, edit, errors, mode } = props;
  const combo = comboLabel(state, row);
  const set = (patch: Partial<VariantRow>, clear: string) => edit((s) => ({ ...s, variants: s.variants.map((r) => (r.key === row.key ? { ...r, ...patch } : r)) }), [`variants.${index}.${clear}`]);
  const error = (field: string) => errors[`variants.${index}.${field}`];
  const cell = "px-2 py-2 align-top";
  const err = (field: string) =>
    error(field) ? (
      <p id={`variant-${index}-${field}-error`} className="mt-1 text-xs font-medium text-sale-deep">
        {error(field)}
      </p>
    ) : null;
  const productPrice = parseMoney(state.price);
  const inherited = Number.isFinite(productPrice) ? formatVnd(productPrice) : T.priceInherit;
  return (
    <tr className={`border-t border-line ${row.active ? "" : "bg-mist/60 text-ink-soft"}`}>
      <th scope="row" className={`${cell} min-w-32 text-left font-semibold`}>
        <span className="block">{combo}</span>
        {row.existing && row.usage.orders > 0 && (
          <span className="mt-1 block text-xs font-normal text-ink-soft" title={T.inUseNote}>
            {T.inUse(row.usage.orders)}. {T.inUseNote}
          </span>
        )}
      </th>
      <td className={`${cell} min-w-44`}>
        <input
          id={`product-variants-${index}-sku`}
          aria-label={`${T.tableSku} ${combo}`}
          aria-invalid={error("sku") ? true : undefined}
          aria-describedby={error("sku") ? `variant-${index}-sku-error` : undefined}
          value={row.sku}
          readOnly={row.existing}
          maxLength={SKU_MAX + 8}
          onChange={(e) => set({ sku: e.target.value.toUpperCase() }, "sku")}
          autoComplete="off"
          spellCheck={false}
          className={`${cellInput} font-mono`}
        />
        {err("sku")}
      </td>
      <td className={`${cell} min-w-32`}>
        <input
          id={`product-variants-${index}-price`}
          aria-label={`${T.tablePrice} ${combo}`}
          aria-invalid={error("price") ? true : undefined}
          aria-describedby={error("price") ? `variant-${index}-price-error` : undefined}
          inputMode="numeric"
          value={row.price}
          onChange={(e) => set({ price: e.target.value }, "price")}
          placeholder={inherited}
          autoComplete="off"
          className={cellInput}
        />
        {err("price")}
      </td>
      <td className={`${cell} min-w-32`}>
        <input
          id={`product-variants-${index}-salePrice`}
          aria-label={`${T.tableSale} ${combo}`}
          aria-invalid={error("salePrice") ? true : undefined}
          aria-describedby={error("salePrice") ? `variant-${index}-salePrice-error` : undefined}
          inputMode="numeric"
          value={row.salePrice}
          onChange={(e) => set({ salePrice: e.target.value }, "salePrice")}
          autoComplete="off"
          className={cellInput}
        />
        {err("salePrice")}
      </td>
      <td className={`${cell} min-w-28`}>
        {row.existing ? (
          <p className="pt-2 text-sm">
            <span className="font-semibold tabular-nums">{T.stockExisting(row.onHand)}</span>
            <span className="block text-xs text-ink-soft">{T.stockExistingNote}</span>
          </p>
        ) : (
          <>
            <input
              id={`product-variants-${index}-stock`}
              aria-label={`${T.variantInitialStock} ${combo}`}
              aria-invalid={error("stock") ? true : undefined}
              aria-describedby={error("stock") ? `variant-${index}-stock-error` : undefined}
              inputMode="numeric"
              value={row.stock}
              onChange={(e) => set({ stock: e.target.value }, "stock")}
              autoComplete="off"
              className={cellInput}
            />
            {err("stock")}
            {mode === "edit" && <p className="mt-1 text-xs text-ink-soft">{T.variantInitialStock}</p>}
          </>
        )}
      </td>
      <td className={`${cell} text-center`}>
        <label className="inline-flex min-h-10 cursor-pointer items-center justify-center">
          <span className="sr-only">{T.activeLabel(combo)}</span>
          <input type="checkbox" checked={row.active} onChange={(e) => set({ active: e.target.checked }, "active")} className="size-5 accent-lagoon" />
        </label>
      </td>
    </tr>
  );
}

export function VariantsSection(props: SectionProps) {
  const { state, change, errors, canManage, mode } = props;
  const problem = groupProblem(state.groups);
  const locked = structureLocked(state);
  return (
    <FormSection id="section-variants" title={T.sections.variants} lead={T.variantsLead}>
      <div className="max-w-sm">
        <TextField
          id="product-sku"
          label={T.sku}
          value={state.sku}
          readOnly={mode === "edit"}
          maxLength={SKU_MAX + 8}
          onChange={(e) => {
            const next = e.target.value.toUpperCase();
            const previous = state.sku.trim();
            // Suggested variant SKUs follow the product SKU while it is being typed (new rows only).
            props.edit(
              (s) => ({
                ...s,
                sku: next,
                variants: s.variants.map((v) => (!v.existing && previous !== "" && v.sku.startsWith(`${previous}-`) ? { ...v, sku: `${next.trim()}${v.sku.slice(previous.length)}` } : v)),
              }),
              ["sku"],
            );
          }}
          error={errors.sku}
          hint={mode === "edit" ? T.skuHintLocked : T.skuHintCreate}
          autoComplete="off"
          spellCheck={false}
        />
      </div>

      {state.groups.length === 0 &&
        (mode === "create" ? (
          <div className="max-w-sm">
            <TextField id="product-stock" label={T.stock} inputMode="numeric" value={state.stock} onChange={(e) => change({ stock: e.target.value }, ["stock"])} error={errors.stock} hint={T.stockHint} autoComplete="off" />
          </div>
        ) : (
          <p className="text-sm text-ink-soft">{T.stockLocked(Number(state.stock) || 0)}</p>
        ))}

      {errors.variants && <SectionError>{errors.variants}</SectionError>}
      {problem && !errors.variants && state.groups.length > 0 && <p className="text-sm text-ink-soft">{problem === "empty" ? T.groupEmpty : T.groupDuplicate}</p>}

      {state.groups.length === 0 && <p className="text-sm text-ink-soft">{T.variantsNone}</p>}
      <ul className="space-y-3">
        {state.groups.map((group, i) => (
          <GroupEditor key={group.key} group={group} index={i} props={props} lockedRemove={locked} />
        ))}
      </ul>
      {canManage && (
        <button type="button" disabled={state.groups.length >= OPTION_GROUPS_MAX} onClick={() => props.edit(addGroup, ["variants"])} className="min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist disabled:opacity-50">
          + {T.groupAdd}
          {state.groups.length >= OPTION_GROUPS_MAX && <span className="ml-1 font-normal text-ink-soft">({T.groupsMax(OPTION_GROUPS_MAX)})</span>}
        </button>
      )}

      {state.groups.length > 0 && (
        <div>
          <p className="text-sm font-semibold" aria-live="polite">
            {state.variants.length > 0 ? T.generated(state.variants.length) : T.generatedNone}
          </p>
          {state.variants.length > 0 && (
            <div className="relative mt-2 overflow-x-auto rounded-tile ring-1 ring-line">
              <table className="w-full min-w-[46rem] text-sm">
                <caption className="sr-only">{T.sections.variants}</caption>
                <thead className="bg-mist/70 text-left text-xs font-semibold text-ink-soft">
                  <tr>
                    <th scope="col" className="px-2 py-2">{T.tableCombo}</th>
                    <th scope="col" className="px-2 py-2">{T.tableSku}</th>
                    <th scope="col" className="px-2 py-2">{T.tablePrice}</th>
                    <th scope="col" className="px-2 py-2">{T.tableSale}</th>
                    <th scope="col" className="px-2 py-2">{T.tableStock}</th>
                    <th scope="col" className="px-2 py-2 text-center">{T.tableActive}</th>
                  </tr>
                </thead>
                <tbody>
                  {state.variants.map((row, i) => (
                    <RowFields key={row.key} row={row} index={i} props={props} />
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <p className="mt-2 text-xs text-ink-soft">{T.skuSuggested}</p>
        </div>
      )}
    </FormSection>
  );
}
