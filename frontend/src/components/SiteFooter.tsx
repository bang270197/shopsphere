import { Logo } from "./Logo";

export function SiteFooter() {
  return (
    <footer className="border-t border-line bg-ink text-shell">
      <div className="mx-auto flex max-w-6xl flex-col gap-4 px-5 py-10 sm:flex-row sm:items-center sm:justify-between sm:px-8">
        <Logo />
        <p className="max-w-prose text-sm text-shell/70">
          ShopSphere is a learning project. Products, prices and orders are sample data only.
        </p>
      </div>
    </footer>
  );
}
