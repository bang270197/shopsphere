import Link from "next/link";
import { PricedLineList } from "@/features/order/PricedLines";
import type { Quote } from "@/lib/models/order";
import { SectionCard } from "./SectionCard";

/** Read-only review of what is being bought. Names, prices and totals come from the system's quote; nothing here is editable. */
export function ItemsSection({ quote }: { quote: Quote | null }) {
  return (
    <SectionCard
      number={2}
      id="checkout-items"
      title="Sản phẩm trong đơn"
      aside={
        <Link href="/gio-hang" className="shrink-0 whitespace-nowrap rounded-tile px-3 py-2 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
          Sửa giỏ hàng
        </Link>
      }
    >
      {quote ? (
        <div className="-m-4 md:-m-5">
          <PricedLineList lines={quote.lines} />
        </div>
      ) : (
        <div role="status" aria-label="Đang tính giá" className="space-y-3">
          {[0, 1].map((i) => (
            <div key={i} className="h-16 animate-pulse rounded-tile bg-line" />
          ))}
        </div>
      )}
      <p className="mt-4 border-t border-line pt-3 text-xs text-ink-soft md:mt-5">Giá và thành tiền do hệ thống tính từ danh mục sản phẩm. Để đổi số lượng, hãy quay lại giỏ hàng.</p>
    </SectionCard>
  );
}
