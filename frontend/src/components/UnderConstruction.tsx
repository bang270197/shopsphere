import Link from "next/link";

/** Clean stand-in for routes built in later phases, so no link in the shell ever 404s. */
export function UnderConstruction({ title, note }: { title: string; note?: string }) {
  return (
    <section className="mx-auto flex max-w-2xl flex-col items-center px-5 py-20 text-center">
      <span aria-hidden="true" className="mb-6 grid size-16 place-items-center rounded-full bg-marigold-soft">
        <span className="size-7 rounded-full border-4 border-marigold" />
      </span>
      <h1 className="font-display text-3xl font-bold tracking-tight">{title}</h1>
      <p className="mt-3 font-medium text-ink-soft">Trang đang được xây dựng</p>
      <p className="mt-1 max-w-[44ch] text-sm text-ink-soft">
        {note ?? "Chúng tôi đang hoàn thiện nội dung này. Bạn có thể tiếp tục mua sắm ở trang chủ."}
      </p>
      <Link href="/" className="mt-7 rounded-tile bg-lagoon px-6 py-3 text-sm font-semibold text-shell hover:bg-lagoon-deep">
        Về trang chủ
      </Link>
    </section>
  );
}
