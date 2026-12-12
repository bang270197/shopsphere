import Link from "next/link";
import { Logo } from "./Logo";

/** Nav targets are placeholders until the catalog, cart and identity tickets land. */
const NAV_ITEMS = ["Products", "Cart", "Account"] as const;

export function SiteHeader() {
  return (
    <header className="border-b border-line bg-shell">
      <div className="mx-auto flex max-w-6xl items-center justify-between gap-6 px-5 py-4 sm:px-8">
        <Link href="/" aria-label="ShopSphere home">
          <Logo />
        </Link>
        <nav aria-label="Primary">
          <ul className="flex items-center gap-1 sm:gap-3">
            {NAV_ITEMS.map((label) => (
              <li key={label}>
                <span
                  aria-disabled="true"
                  title="Coming soon"
                  className="inline-flex cursor-not-allowed items-center gap-2 rounded-full px-3 py-2 text-sm font-medium text-ink-soft sm:px-4"
                >
                  {label}
                  {label === "Cart" && (
                    <span className="grid min-w-5 place-items-center rounded-full bg-mist px-1.5 text-xs font-semibold text-ink">
                      0
                    </span>
                  )}
                </span>
              </li>
            ))}
          </ul>
        </nav>
      </div>
    </header>
  );
}
