"use client";

import Link from "next/link";
import { listCategoriesSync } from "@/lib/api/catalog";
import { TONE_CLASSES } from "@/lib/tones";
import { CategoryIcon } from "./CategoryIcon";
import { useCatalogData } from "./useCatalog";

const COPY = {
  product: {
    title: "Không tìm thấy sản phẩm",
    message: "Sản phẩm này có thể đã ngừng kinh doanh hoặc đường dẫn không đúng. Bạn thử tìm lại bằng tên sản phẩm hoặc chọn một ngành hàng bên dưới.",
  },
  category: {
    title: "Không tìm thấy danh mục",
    message: "Danh mục này không còn hiển thị hoặc đường dẫn đã thay đổi. Bạn thử tìm lại bằng tên sản phẩm hoặc chọn một ngành hàng bên dưới.",
  },
} as const;

/**
 * "Not found" for a product or category page, with the categories the store lists now as a way out. Also drawn by the
 * client when the saved catalog says a server-rendered page no longer exists (hidden or renamed by staff, 0018).
 */
export function CatalogNotFound({ kind }: { kind: keyof typeof COPY }) {
  const categories = useCatalogData(listCategoriesSync);
  const copy = COPY[kind];
  return (
    <section className="mx-auto max-w-3xl px-4 py-12 md:py-16">
      <div className="rounded-slot border-2 border-dashed border-line bg-shell px-5 py-10 text-center sm:px-10">
        <span aria-hidden="true" className="mx-auto mb-4 grid size-12 place-items-center rounded-full bg-marigold-soft">
          <span className="size-5 rounded-full border-4 border-marigold" />
        </span>
        <h1 className="font-display text-2xl font-bold">{copy.title}</h1>
        <p className="mx-auto mt-2 max-w-[48ch] text-sm text-ink-soft">{copy.message}</p>
        <div className="mt-6 flex flex-wrap justify-center gap-3">
          <Link href="/tim-kiem" className="rounded-tile bg-lagoon px-6 py-3 text-sm font-semibold text-shell hover:bg-lagoon-deep">
            Tìm sản phẩm
          </Link>
          <Link href="/" className="rounded-tile border-2 border-line px-6 py-3 text-sm font-semibold hover:border-lagoon">
            Về trang chủ
          </Link>
        </div>
        <p className="mb-3 mt-8 text-sm font-semibold">Xem theo ngành hàng</p>
        <ul className="mx-auto flex max-w-2xl flex-wrap justify-center gap-2">
          {categories.map((c) => {
            const tone = TONE_CLASSES[c.tone];
            return (
              <li key={c.slug}>
                <Link href={`/danh-muc/${c.slug}`} className={`flex min-h-10 items-center gap-2 rounded-full py-1 pl-1.5 pr-3.5 text-sm font-medium ${tone.bg} ${tone.fg} hover:brightness-95`}>
                  <CategoryIcon icon={c.icon} className="size-6" />
                  {c.name}
                </Link>
              </li>
            );
          })}
        </ul>
      </div>
    </section>
  );
}
