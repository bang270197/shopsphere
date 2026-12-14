import Link from "next/link";
import { buildListingHref } from "../listing-url";
import type { ListingContext } from "./ListingContext";

/** "Đang hiển thị X / Y" with a link-based "Xem thêm" that writes `trang` to the URL. */
export function LoadMore({ ctx, shown, total }: { ctx: ListingContext; shown: number; total: number }) {
  const { basePath, state, categoryInPath } = ctx;
  const hasMore = shown < total;
  return (
    <div className="mt-8 flex flex-col items-center gap-3">
      <p role="status" className="text-sm text-ink-soft">
        Đang hiển thị {shown} / {total} sản phẩm
      </p>
      <div aria-hidden="true" className="h-1 w-48 overflow-hidden rounded-full bg-line">
        <div className="h-full rounded-full bg-lagoon" style={{ width: `${Math.round((shown / total) * 100)}%` }} />
      </div>
      {hasMore && (
        <Link
          href={buildListingHref(basePath, state, { page: state.page + 1 }, categoryInPath)}
          scroll={false}
          className="mt-1 rounded-tile border-2 border-lagoon bg-shell px-10 py-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft"
        >
          Xem thêm
        </Link>
      )}
    </div>
  );
}
