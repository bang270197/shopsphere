import Link from "next/link";
import { SectionHeading } from "../SectionHeading";
import { FlashSale } from "./FlashSale";

const OFFERS = [
  {
    kind: "Voucher",
    title: "Giảm 50.000₫",
    text: "Cho đơn từ 500.000₫",
    detail: "Mã SHOP50, hết hạn 31/12",
    tone: "bg-sale-soft text-sale-deep",
    href: "/khuyen-mai",
  },
  {
    kind: "Vận chuyển",
    title: "Miễn phí giao hàng",
    text: "Cho đơn từ 299.000₫",
    detail: "Áp dụng toàn quốc",
    tone: "bg-lagoon-soft text-lagoon-deep",
    href: "/khuyen-mai",
  },
  {
    kind: "Thanh toán",
    title: "Hoàn 5% khi trả bằng ví điện tử",
    text: "Tối đa 50.000₫ mỗi đơn",
    detail: "Không giới hạn số lần dùng",
    tone: "bg-marigold-soft text-amber-deep",
    href: "/khuyen-mai",
  },
];

/** Introduces the current ưu đãi: voucher, free shipping, payment offer, then the flash sale slot. */
export function OffersArea() {
  return (
    <section aria-labelledby="offers-heading" className="mx-auto max-w-7xl px-3 py-6 md:px-8">
      <SectionHeading
        id="offers-heading"
        title="Ưu đãi đang diễn ra"
        description="Voucher, miễn phí vận chuyển và ưu đãi thanh toán áp dụng đến hết tháng"
        href="/khuyen-mai"
        linkLabel="Tất cả ưu đãi"
      />
      <ul className="mb-4 grid gap-3 md:grid-cols-3">
        {OFFERS.map((offer) => (
          <li key={offer.title}>
            <Link
              href={offer.href}
              className={`flex h-full flex-col gap-0.5 rounded-tile border border-current/10 px-4 py-3.5 hover:shadow-md ${offer.tone}`}
            >
              <span className="text-xs font-semibold">{offer.kind}</span>
              <span className="font-display text-lg font-bold leading-snug">{offer.title}</span>
              <span className="text-sm">{offer.text}</span>
              <span className="mt-1 text-xs opacity-80">{offer.detail}</span>
            </Link>
          </li>
        ))}
      </ul>
      <FlashSale />
    </section>
  );
}
