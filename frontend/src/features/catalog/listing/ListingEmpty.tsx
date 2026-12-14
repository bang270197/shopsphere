import Link from "next/link";
import { CategoryIcon } from "../CategoryIcon";
import type { Category } from "@/lib/models/catalog";
import { TONE_CLASSES } from "@/lib/tones";

interface ListingEmptyProps {
  /** Link that drops every filter but keeps the search text; absent when nothing is filtered. */
  clearHref?: string;
  query?: string;
  categories: Category[];
}

/** No results: say why, offer a way out (clear filters), tips and category shortcuts. */
export function ListingEmpty({ clearHref, query, categories }: ListingEmptyProps) {
  return (
    <div className="rounded-slot border-2 border-dashed border-line bg-shell px-5 py-10 text-center sm:px-10">
      <span aria-hidden="true" className="mx-auto mb-4 grid size-12 place-items-center rounded-full bg-marigold-soft">
        <span className="size-5 rounded-full border-4 border-marigold" />
      </span>
      <h2 className="font-display text-xl font-bold">
        {query ? `Không tìm thấy sản phẩm cho “${query}”` : "Không có sản phẩm phù hợp"}
      </h2>
      <p className="mx-auto mt-1.5 max-w-[48ch] text-sm text-ink-soft">
        {clearHref ? "Các bộ lọc hiện tại đang loại hết sản phẩm. Hãy nới lỏng hoặc xóa bộ lọc." : "Thử từ khóa khác hoặc chọn một danh mục bên dưới."}
      </p>
      {clearHref && (
        <Link href={clearHref} className="mt-5 inline-block rounded-tile bg-lagoon px-6 py-3 text-sm font-semibold text-shell hover:bg-lagoon-deep">
          Xóa bộ lọc
        </Link>
      )}
      <ul className="mx-auto mt-6 max-w-[46ch] space-y-1 text-left text-sm text-ink-soft">
        <li>Kiểm tra lỗi chính tả hoặc gõ ngắn hơn, ví dụ “tai nghe” thay vì “tai nghe bluetooth chống ồn”.</li>
        <li>Tìm theo tên sản phẩm, thương hiệu hoặc danh mục; không cần gõ dấu.</li>
      </ul>
      <p className="mb-3 mt-7 text-sm font-semibold">Hoặc xem theo danh mục</p>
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
  );
}
