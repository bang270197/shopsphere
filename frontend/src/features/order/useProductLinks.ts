"use client";

import { useEffect, useMemo, useState } from "react";
import { useCatalogSnapshot } from "@/features/catalog/useCatalog";
import { getProductsByIds } from "@/lib/api";
import type { PricedLine } from "@/lib/models/order";

/**
 * Which ordered products still exist in the live catalog, as `productHref(line)`: a product page link, or `undefined`
 * (plain text) for a product that was removed. This is the one live lookup the order detail makes, and it only decides
 * a link: names, SKUs, options and prices always come from the stored order snapshot.
 */
export function useProductLinks(lines: PricedLine[]): (line: PricedLine) => string | undefined {
  const idsKey = useMemo(() => [...new Set(lines.map((l) => l.productId))].sort().join(","), [lines]);
  const [slugs, setSlugs] = useState<Record<string, string>>({});
  // A product staff hid or renamed stops (or starts) linking; the order itself keeps its snapshot.
  const catalogSnapshot = useCatalogSnapshot();

  useEffect(() => {
    let cancelled = false;
    const ids = idsKey ? idsKey.split(",") : [];
    getProductsByIds(ids).then(
      (products) => !cancelled && setSlugs(Object.fromEntries(products.map((p) => [p.id, p.slug]))),
      () => undefined,
    );
    return () => {
      cancelled = true;
    };
  }, [idsKey, catalogSnapshot]);

  return (line) => (slugs[line.productId] ? `/san-pham/${slugs[line.productId]}` : undefined);
}
