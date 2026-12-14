import Link from "next/link";

const TILES = [
  { title: "Voucher 100.000₫", text: "Cho đơn hàng đầu tiên", href: "/khuyen-mai", tone: "bg-sale-soft text-sale-deep" },
  { title: "Trả góp 0%", text: "Qua thẻ tín dụng, kỳ hạn đến 12 tháng", href: "/khuyen-mai", tone: "bg-marigold-soft text-amber-deep" },
];

export function PromoTiles() {
  return (
    <ul className="grid grid-cols-2 gap-3 lg:grid-cols-1 lg:grid-rows-2">
      {TILES.map((tile) => (
        <li key={tile.title}>
          <Link
            href={tile.href}
            className={`flex h-full min-h-24 flex-col justify-center rounded-slot px-4 py-3 hover:shadow-md sm:px-5 ${tile.tone}`}
          >
            <span className="font-display text-base font-bold leading-snug sm:text-xl">{tile.title}</span>
            <span className="mt-0.5 text-xs sm:text-sm">{tile.text}</span>
          </Link>
        </li>
      ))}
    </ul>
  );
}
