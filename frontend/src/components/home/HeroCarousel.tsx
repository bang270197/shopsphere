"use client";

import Link from "next/link";
import { useState } from "react";
import { CategoryIcon } from "@/features/catalog/CategoryIcon";
import type { ArtIcon } from "@/lib/models/catalog";

interface Slide {
  title: string;
  text: string;
  cta: string;
  href: string;
  icon: ArtIcon;
  bg: string;
  button: string;
}

const SLIDES: Slide[] = [
  {
    title: "Sale đôi 12.12: giảm đến 50%",
    text: "Hàng nghìn sản phẩm giảm sâu, kèm voucher đến 50.000₫.",
    cta: "Mua ngay",
    href: "/khuyen-mai",
    icon: "phone",
    bg: "bg-lagoon text-shell",
    button: "bg-marigold text-ink hover:bg-shell",
  },
  {
    title: "Freeship toàn quốc cho đơn từ 299.000₫",
    text: "Đặt hôm nay, nhận hàng trong 1 đến 3 ngày.",
    cta: "Xem ưu đãi",
    href: "/khuyen-mai",
    icon: "home",
    bg: "bg-marigold text-ink",
    button: "bg-ink text-shell hover:bg-lagoon-deep",
  },
  {
    title: "Laptop và phụ kiện giá tốt cho mùa học mới",
    text: "Mỏng nhẹ, pin trâu, bảo hành chính hãng.",
    cta: "Xem laptop",
    href: "/danh-muc/laptop",
    icon: "laptop",
    bg: "bg-ink text-shell",
    button: "bg-marigold text-ink hover:bg-shell",
  },
];

export function HeroCarousel() {
  const [index, setIndex] = useState(0);
  const go = (next: number) => setIndex((next + SLIDES.length) % SLIDES.length);

  return (
    <section
      aria-roledescription="carousel"
      aria-label="Chương trình khuyến mãi nổi bật"
      className="relative overflow-hidden rounded-slot"
    >
      <div className="flex transition-transform duration-500 ease-out" style={{ transform: `translateX(-${index * 100}%)` }}>
        {SLIDES.map((slide, i) => (
          <div
            key={slide.title}
            role="group"
            aria-roledescription="slide"
            aria-label={`${i + 1} trên ${SLIDES.length}`}
            aria-hidden={i !== index}
            className={`relative grid min-h-52 w-full shrink-0 items-center overflow-hidden px-5 py-8 sm:min-h-72 sm:px-16 ${slide.bg}`}
          >
            <div aria-hidden="true" className="pointer-events-none absolute -right-14 top-1/2 size-52 opacity-40 sm:opacity-100 -translate-y-1/2 sm:right-6 sm:size-72">
              <div className="absolute inset-0 rounded-full border-2 border-dashed border-current opacity-30" />
              <div className="absolute inset-[16%] grid place-items-center rounded-full bg-shell/15">
                <CategoryIcon icon={slide.icon} className="size-1/2 opacity-90" />
              </div>
              <div className="absolute right-[8%] top-[12%] size-[16%] rounded-full bg-marigold ring-4 ring-shell/20" />
            </div>
            <div className="relative max-w-[17rem] sm:max-w-md">
              <h2 className="font-display text-2xl font-bold leading-tight tracking-tight sm:text-4xl">{slide.title}</h2>
              <p className="mt-2 text-sm opacity-90 sm:text-base">{slide.text}</p>
              <Link
                href={slide.href}
                tabIndex={i === index ? 0 : -1}
                className={`mt-5 inline-flex rounded-tile px-5 py-2.5 text-sm font-semibold ${slide.button}`}
              >
                {slide.cta}
              </Link>
            </div>
          </div>
        ))}
      </div>

      <div className="absolute inset-x-0 bottom-3 flex items-center justify-center gap-2">
        {SLIDES.map((slide, i) => (
          <button
            key={slide.title}
            type="button"
            aria-label={`Xem banner ${i + 1}`}
            aria-current={i === index}
            onClick={() => setIndex(i)}
            className={`h-2 rounded-full bg-shell transition-all ${i === index ? "w-6" : "w-2 opacity-60"}`}
          />
        ))}
      </div>
      <button
        type="button"
        aria-label="Banner trước"
        onClick={() => go(index - 1)}
        className="absolute left-2 top-1/2 hidden size-10 -translate-y-1/2 place-items-center rounded-full bg-shell/90 text-ink shadow hover:bg-shell sm:grid"
      >
        <span aria-hidden="true">‹</span>
      </button>
      <button
        type="button"
        aria-label="Banner sau"
        onClick={() => go(index + 1)}
        className="absolute right-2 top-1/2 hidden size-10 -translate-y-1/2 place-items-center rounded-full bg-shell/90 text-ink shadow hover:bg-shell sm:grid"
      >
        <span aria-hidden="true">›</span>
      </button>
    </section>
  );
}
