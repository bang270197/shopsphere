import Link from "next/link";

export function EmptyState({ title, message, href = "/", action = "Về trang chủ" }: {
  title: string;
  message: string;
  href?: string;
  action?: string;
}) {
  return (
    <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-14 text-center">
      <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
      <p className="font-display text-lg font-semibold">{title}</p>
      <p className="mt-1.5 max-w-[44ch] text-sm text-ink-soft">{message}</p>
      <Link href={href} className="mt-5 rounded-tile bg-lagoon px-5 py-2.5 text-sm font-semibold text-shell hover:bg-lagoon-deep">
        {action}
      </Link>
    </div>
  );
}
