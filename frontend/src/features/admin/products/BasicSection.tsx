"use client";

import { SelectField, TextField } from "@/features/identity/FormField";
import { slugFromName } from "@/lib/api/categoryRules";
import { BRAND_MAX, PRODUCT_NAME_MAX } from "@/lib/api/productRules";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import type { AdminCategory } from "@/lib/models/admin";
import { FormSection } from "./fields";
import { cleanedLength } from "./textLength";
import type { SectionProps } from "./sectionProps";

const T = PRODUCT_ADMIN.form;

export function BasicSection({ state, change, errors, mode, tree, savedSlug }: SectionProps & { tree: AdminCategory[]; savedSlug?: string }) {
  const slug = state.slugTouched ? state.slug : slugFromName(state.name);
  const slugChanged = mode === "edit" && savedSlug !== undefined && slug.trim() !== "" && slug !== savedSlug;
  const category = tree.find((c) => c.id === state.categoryId);
  return (
    <FormSection id="section-basic" title={T.sections.basic}>
      <TextField
        id="product-name"
        label={T.name}
        value={state.name}
        onChange={(e) => change({ name: e.target.value }, ["name", "slug"])}
        error={errors.name}
        hint={<span aria-live="polite">{T.nameCount(cleanedLength(state.name), PRODUCT_NAME_MAX)}</span>}
        autoComplete="off"
      />
      <div>
        <TextField
          id="product-slug"
          label={T.slug}
          value={slug}
          onChange={(e) => change({ slug: e.target.value, slugTouched: e.target.value !== "" }, ["slug"])}
          error={errors.slug}
          hint={T.slugHint}
          autoComplete="off"
          spellCheck={false}
        />
        <p className="mt-1.5 break-all text-xs text-ink-soft">{T.slugPreview(`/san-pham/${slug === "" ? "…" : slug}`)}</p>
        {slugChanged && (
          <p role="status" className="mt-2 rounded-tile bg-marigold-soft px-3 py-2 text-xs font-medium text-amber-deep">
            {T.slugChangeWarning(`/san-pham/${savedSlug}`)}
          </p>
        )}
      </div>
      <TextField id="product-brand" label={T.brand} value={state.brand} onChange={(e) => change({ brand: e.target.value }, ["brand"])} error={errors.brand} hint={T.nameCount(cleanedLength(state.brand), BRAND_MAX)} autoComplete="off" />
      <div className="grid gap-4 sm:grid-cols-2">
        <SelectField
          id="product-category"
          label={T.category}
          value={state.categoryId}
          onChange={(e) => change({ categoryId: e.target.value, subcategoryId: "" }, ["category", "subcategory"])}
          error={errors.category}
        >
          <option value="">{T.categoryPlaceholder}</option>
          {tree.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name}
              {c.hidden ? T.hiddenSuffix : ""}
            </option>
          ))}
        </SelectField>
        <SelectField
          id="product-subcategory"
          label={T.subcategory}
          value={state.subcategoryId}
          onChange={(e) => change({ subcategoryId: e.target.value }, ["subcategory"])}
          error={errors.subcategory}
          disabled={!category}
        >
          <option value="">{T.subcategoryPlaceholder}</option>
          {category?.children.map((s) => (
            <option key={s.id} value={s.id}>
              {s.name}
              {s.hidden ? T.hiddenSuffix : ""}
            </option>
          ))}
        </SelectField>
      </div>
    </FormSection>
  );
}
