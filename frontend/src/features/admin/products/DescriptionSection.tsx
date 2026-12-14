"use client";

import { DESCRIPTION_MAX, SHORT_DESCRIPTION_MAX } from "@/lib/api/productRules";
import { PRODUCT_ADMIN } from "@/lib/labels/admin";
import { AreaField, FormSection } from "./fields";
import type { SectionProps } from "./sectionProps";

const T = PRODUCT_ADMIN.form;

export function DescriptionSection({ state, change, errors }: SectionProps) {
  return (
    <FormSection id="section-description" title={T.sections.description}>
      <AreaField
        id="product-shortDescription"
        label={T.shortDescription}
        rows={2}
        value={state.shortDescription}
        onChange={(e) => change({ shortDescription: e.target.value }, ["shortDescription"])}
        error={errors.shortDescription}
        hint={
          <>
            {T.shortDescriptionHint} <span aria-live="polite">{T.count(state.shortDescription.trim().length, SHORT_DESCRIPTION_MAX)}</span>
          </>
        }
      />
      <AreaField
        id="product-description"
        label={T.description}
        rows={8}
        value={state.description}
        onChange={(e) => change({ description: e.target.value }, ["description"])}
        error={errors.description}
        hint={
          <>
            {T.descriptionHint} <span aria-live="polite">{T.count(state.description.trim().length, DESCRIPTION_MAX)}</span>
          </>
        }
      />
    </FormSection>
  );
}
