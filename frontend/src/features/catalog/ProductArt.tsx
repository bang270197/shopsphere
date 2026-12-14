"use client";

import Image from "next/image";
import { isRemote } from "@/lib/imageUrl";
import { findCategoryOf } from "@/lib/api/catalogStore";
import type { Product } from "@/lib/models/catalog";
import { TONE_CLASSES } from "@/lib/tones";
import { CategoryIcon } from "./CategoryIcon";
import { useCatalogData } from "./useCatalog";

/** Offsets for the accent disc so neighbouring cards in one category do not look identical. */
const ACCENTS = ["right-[12%] top-[14%]", "left-[12%] top-[14%]", "right-[12%] bottom-[14%]", "left-[12%] bottom-[14%]"];

/** Pictogram size and tilt per image index. */
const POSES = ["size-[46%]", "size-[40%] -rotate-6", "size-[52%] rotate-6"];

/**
 * Product image. Shows the real image when `imageUrl` is set; otherwise a local placeholder
 * (category tint + pictogram) so the layout is final before photography exists.
 */
export function ProductArt({
  product,
  index = 0,
  sizes = "(min-width: 1024px) 20vw, 50vw",
  priority = false,
}: {
  product: Product;
  /** Which of the product's images to draw; the card uses the first. */
  index?: number;
  sizes?: string;
  priority?: boolean;
}) {
  // The artwork takes its tint and pictogram from the product's category, which staff can change (0018).
  const category = useCatalogData(() => findCategoryOf(product));
  const cover = product.images[index];
  if (cover?.url) {
    return (
      <div className="relative aspect-square w-full overflow-hidden bg-mist">
        <Image src={cover.url} alt={cover.alt} fill sizes={sizes} priority={priority} unoptimized={isRemote(cover.url)} className="object-cover" />
      </div>
    );
  }

  const tone = TONE_CLASSES[category?.tone ?? "slate"];
  const accent = ACCENTS[(Number(product.id.slice(1)) + index) % ACCENTS.length];
  // Alternate shots of the same product tilt and rescale the pictogram so thumbnails read as different views.
  const pose = POSES[index % POSES.length];

  return (
    <div
      role="img"
      aria-label={`Ảnh minh họa: ${product.name}${index > 0 ? `, ảnh ${index + 1}` : ""}`}
      className={`relative grid aspect-square w-full place-items-center overflow-hidden ${tone.bg} ${tone.fg}`}
    >
      <span aria-hidden="true" className={`absolute ${accent} size-[22%] rounded-full bg-current opacity-15`} />
      <CategoryIcon icon={category?.icon ?? "book"} className={`relative ${pose}`} />
    </div>
  );
}
