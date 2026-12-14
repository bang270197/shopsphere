import Link from "next/link";

interface SectionHeadingProps {
  id: string;
  title: string;
  /** Short line under the title. */
  description?: string;
  href?: string;
  linkLabel?: string;
}

export function SectionHeading({ id, title, description, href, linkLabel = "Xem tất cả" }: SectionHeadingProps) {
  return (
    <div className="mb-4 flex items-end justify-between gap-4">
      <div>
        <h2 id={id} className="font-display text-xl font-bold tracking-tight sm:text-2xl">
          {title}
        </h2>
        {description && <p className="mt-0.5 text-sm text-ink-soft">{description}</p>}
      </div>
      {href && (
        <Link href={href} className="shrink-0 text-sm font-semibold text-lagoon hover:underline">
          {linkLabel}
        </Link>
      )}
    </div>
  );
}
