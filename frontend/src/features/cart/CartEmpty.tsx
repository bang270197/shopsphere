import Link from "next/link";
import type { ReactNode } from "react";
import { CartIcon } from "@/components/Icons";

/** Empty cart: an invitation to shop, with suggested products (server-rendered by the page). */
export function CartEmpty({ continueHref, suggestions }: { continueHref: string; suggestions?: ReactNode }) {
  return (
    <div>
      <div className="flex flex-col items-center rounded-slot bg-shell px-6 py-12 text-center ring-1 ring-line">
        <span aria-hidden="true" className="relative mb-5 grid size-24 place-items-center rounded-full bg-marigold-soft text-lagoon">
          <CartIcon className="size-12" />
          <span className="absolute -right-1 top-3 size-5 rounded-full border-4 border-marigold bg-shell" />
        </span>
        <h2 className="font-display text-2xl font-bold tracking-tight">Giỏ hàng của bạn đang trống</h2>
        <p className="mt-2 max-w-[40ch] text-sm text-ink-soft">Chọn vài sản phẩm bạn thích, chúng sẽ xuất hiện ở đây để bạn thanh toán một lần.</p>
        <Link href={continueHref} className="mt-6 grid min-h-12 place-items-center rounded-tile bg-lagoon px-8 text-base font-semibold text-shell hover:bg-lagoon-deep">
          Tiếp tục mua sắm
        </Link>
      </div>
      {suggestions}
    </div>
  );
}
