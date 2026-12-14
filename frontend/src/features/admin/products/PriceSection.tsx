"use client";

import { discountPercent } from "@/lib/format";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import { FormSection, MoneyField } from "./fields";
import { parseMoney } from "./productForm";
import type { SectionProps } from "./sectionProps";

const T = PRODUCT_ADMIN.form;

export function PriceSection({ state, change, errors }: SectionProps) {
  const price = parseMoney(state.price);
  const sale = state.salePrice.trim() === "" ? Number.NaN : parseMoney(state.salePrice);
  const percent = Number.isFinite(price) && Number.isFinite(sale) ? discountPercent(price, sale) : 0;
  return (
    <FormSection id="section-price" title={T.sections.price} lead={state.variants.length > 0 ? T.priceVariantsLead : undefined}>
      <div className="grid gap-4 sm:grid-cols-2">
        <MoneyField id="product-price" label={T.price} value={state.price} onChange={(value) => change({ price: value }, ["price", "salePrice"])} error={errors.price} hint={T.priceHint} placeholder="1250000" />
        <MoneyField
          id="product-salePrice"
          label={T.salePrice}
          value={state.salePrice}
          onChange={(value) => change({ salePrice: value }, ["salePrice"])}
          error={errors.salePrice}
          hint={percent > 0 ? <span className="mr-1.5 font-semibold text-sale-deep">{T.salePercent(percent)}.</span> : T.salePriceHint}
          placeholder={T.salePricePlaceholder}
        />
      </div>
      <p className="rounded-tile bg-mist px-3 py-2 text-sm leading-6 text-ink-soft">{T.priceNote}</p>
    </FormSection>
  );
}
