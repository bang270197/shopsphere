"use client";

import Link from "next/link";
import { CategoryIcon } from "@/features/catalog/CategoryIcon";
import { useCatalogData } from "@/features/catalog/useCatalog";
import { listCategoriesSync } from "@/lib/api/catalog";
import { TONE_CLASSES } from "@/lib/tones";
import { SectionHeading } from "../SectionHeading";

/** Home shortcuts to the categories staff leave visible (0018): the seed in the server HTML, the saved catalog after hydration. */
export function CategoryShortcuts() {
  const categories = useCatalogData(listCategoriesSync);
  return (
    <section aria-labelledby="categories-heading" className="mx-auto max-w-7xl px-3 py-6 md:px-8">
      <SectionHeading id="categories-heading" title="Danh mục sản phẩm" />
      <ul className="grid grid-cols-4 gap-2 rounded-slot border border-line bg-shell p-3 sm:gap-3 lg:grid-cols-8">
        {categories.map((category) => {
          const tone = TONE_CLASSES[category.tone];
          return (
            <li key={category.slug}>
              <Link
                href={`/danh-muc/${category.slug}`}
                className="flex h-full flex-col items-center gap-2 rounded-tile px-1 py-2 text-center hover:bg-mist"
              >
                <span className={`grid size-14 place-items-center rounded-full sm:size-16 ${tone.bg} ${tone.fg}`}>
                  <CategoryIcon icon={category.icon} className="size-7 sm:size-8" />
                </span>
                <span className="text-xs font-medium leading-snug sm:text-sm">{category.name}</span>
              </Link>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
