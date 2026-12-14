"use client";

import { TextField } from "@/features/identity/FormField";
import { ProductArt } from "@/features/catalog/ProductArt";
import { ALT_MAX, IMAGES_MAX } from "@/lib/api/productRules";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import type { Product } from "@/lib/models/catalog";
import { FormSection } from "./fields";
import { newKey, type FormState, type ImageRow } from "./productForm";
import { RowButtons, moveItem } from "./RowButtons";
import type { SectionProps } from "./sectionProps";

const T = PRODUCT_ADMIN.form;

/** A stand-in product so the real artwork component draws a preview: placeholders take the chosen category's tone and icon. */
export function draftProduct(state: FormState, categorySlug: string, id: string): Product {
  return {
    id,
    sku: state.sku,
    slug: state.slug,
    name: state.name,
    brand: state.brand,
    categorySlug,
    subcategorySlug: "",
    createdAt: "",
    images: state.images.map((i) => ({ alt: i.alt, ...(i.kind === "url" && i.url.trim() ? { url: i.url.trim() } : {}) })),
    description: "",
    specs: [],
    price: 0,
    soldCount: 0,
    stock: 99,
  };
}

export function ImagesSection({ state, edit, errors, canManage, preview }: SectionProps & { preview: Product }) {
  const setRow = (key: string, patch: Partial<ImageRow>, index: number) => edit((s) => ({ ...s, images: s.images.map((r) => (r.key === key ? { ...r, ...patch } : r)) }), [`images.${index}`]);
  const add = (kind: ImageRow["kind"]) =>
    edit((s) => ({ ...s, images: [...s.images, { key: newKey(), kind, url: "", alt: T.imageAltDefault(s.name.trim(), s.images.length + 1) }] }), ["images"]);

  return (
    <FormSection id="section-images" title={T.sections.images} lead={T.imagesLead}>
      <p className="rounded-tile bg-marigold-soft/60 px-3 py-2 text-sm leading-6 text-amber-deep" data-testid="upload-help">
        {T.imagesHelp}
      </p>
      {errors.images && (
        <p role="alert" data-section-error tabIndex={-1} className="text-sm font-medium text-sale-deep">
          {errors.images}
        </p>
      )}
      <ul className="space-y-3">
        {state.images.map((row, i) => (
          <li key={row.key} className="grid grid-cols-[4.5rem_minmax(0,1fr)] gap-x-3 gap-y-2 rounded-tile border border-line p-3 sm:grid-cols-[4.5rem_minmax(0,1fr)_auto]">
            <div className="size-[4.5rem] overflow-hidden rounded-tile ring-1 ring-line">
              <ProductArt product={preview} index={i} sizes="72px" />
            </div>
            <div className="min-w-0 space-y-3">
              <p className="flex flex-wrap items-center gap-2 text-sm font-semibold">
                {T.imageLabel(i + 1)}
                {i === 0 && <span className="rounded-full bg-lagoon-soft px-2 py-0.5 text-xs font-semibold text-lagoon-deep">{T.imageMain}</span>}
                {row.kind === "placeholder" && <span className="rounded-full bg-mist px-2 py-0.5 text-xs font-medium text-ink-soft">{T.imagePlaceholder}</span>}
              </p>
              {row.kind === "url" ? (
                <TextField id={`product-images-${i}-url`} label={T.imageUrl} value={row.url} onChange={(e) => setRow(row.key, { url: e.target.value }, i)} error={errors[`images.${i}.url`]} placeholder="https://" autoComplete="off" spellCheck={false} />
              ) : (
                <p className="text-xs text-ink-soft">{T.imagePlaceholderNote}</p>
              )}
              <TextField id={`product-images-${i}-alt`} label={T.imageAlt} value={row.alt} maxLength={ALT_MAX + 20} onChange={(e) => setRow(row.key, { alt: e.target.value }, i)} error={errors[`images.${i}.alt`]} autoComplete="off" />
            </div>
            {canManage && (
              <div className="col-span-2 sm:col-span-1 sm:col-start-3 sm:row-start-1">
                <RowButtons
                  index={i}
                  total={state.images.length}
                  labels={{ up: T.imageUp(i + 1), down: T.imageDown(i + 1), remove: T.imageRemove(i + 1) }}
                  onMove={(to) => edit((s) => ({ ...s, images: moveItem(s.images, i, to) }), ["images"])}
                  onRemove={() => edit((s) => ({ ...s, images: s.images.filter((r) => r.key !== row.key), variants: s.variants.map((v) => (v.imageKey === row.key ? { ...v, imageKey: undefined } : v)) }), ["images"])}
                />
              </div>
            )}
          </li>
        ))}
      </ul>
      {canManage && (
        <div className="flex flex-wrap gap-2">
          <button type="button" disabled={state.images.length >= IMAGES_MAX} onClick={() => add("url")} className="min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist disabled:opacity-50">
            + {T.addUrl}
          </button>
          <button type="button" disabled={state.images.length >= IMAGES_MAX} onClick={() => add("placeholder")} className="min-h-10 rounded-tile border border-line bg-shell px-4 text-sm font-semibold hover:bg-mist disabled:opacity-50">
            + {T.addPlaceholder}
          </button>
        </div>
      )}
    </FormSection>
  );
}
