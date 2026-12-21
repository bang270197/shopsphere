import Link from "next/link";
import { Logo } from "./Logo";
import { CartIcon, SearchIcon } from "./Icons";
import { MegaMenu } from "./MegaMenu";
import { MobileDrawer } from "./MobileDrawer";
import { HeaderAccount } from "@/features/identity/HeaderAccount";
import { CartBadge } from "@/features/cart/CartBadge";

function SearchBox({ className = "" }: { className?: string }) {
  return (
    <form action="/tim-kiem" role="search" className={`flex ${className}`}>
      <label htmlFor="site-search" className="sr-only">
        Tìm kiếm sản phẩm
      </label>
      <input
        id="site-search"
        name="q"
        type="search"
        autoComplete="off"
        placeholder="Tìm điện thoại, laptop, sữa bột, sách…"
        className="min-w-0 flex-1 rounded-l-tile border-2 border-r-0 border-lagoon bg-shell px-4 py-2.5 text-sm placeholder:text-ink-soft focus-visible:outline-offset-0"
      />
      <button
        type="submit"
        aria-label="Tìm kiếm"
        className="grid w-12 place-items-center rounded-r-tile bg-lagoon text-shell hover:bg-lagoon-deep"
      >
        <SearchIcon />
      </button>
    </form>
  );
}

export function SiteHeader() {
  return (
    <header className="relative border-b border-line bg-shell md:sticky md:top-0 md:z-40">
      <div className="hidden bg-ink text-xs text-shell/80 md:block">
        <div className="mx-auto flex max-w-7xl items-center justify-between px-8 py-1.5">
          <p>Hotline 1900 6868 (8:00 đến 22:00 mỗi ngày)</p>
          <ul className="flex gap-5">
            <li>
              <Link href="/don-hang" className="hover:text-shell hover:underline">
                Tra cứu đơn hàng
              </Link>
            </li>
            <li>
              <Link href="/ho-tro/trung-tam-tro-giup" className="hover:text-shell hover:underline">
                Trung tâm trợ giúp
              </Link>
            </li>
          </ul>
        </div>
      </div>

      <div className="mx-auto flex max-w-7xl items-center gap-2 px-3 py-2 max-[359px]:gap-1 max-[359px]:px-2 md:gap-6 md:px-8 md:py-3">
        <MobileDrawer />
        <Link href="/" aria-label="ShopSphere, trang chủ" className="shrink-0">
          <Logo />
        </Link>
        <SearchBox className="hidden flex-1 md:flex" />
        <nav aria-label="Tài khoản và giỏ hàng" className="ml-auto flex items-center gap-1 max-[359px]:gap-0 md:ml-0">
          <HeaderAccount />
          <Link
            href="/gio-hang"
            className="relative flex min-h-11 items-center gap-2 rounded-full px-3 text-sm font-medium hover:bg-mist"
          >
            <CartIcon />
            <span className="hidden lg:inline">Giỏ hàng</span>
            <span className="sr-only lg:hidden">Giỏ hàng</span>
            <CartBadge className="absolute right-0.5 top-0.5 lg:static" />
          </Link>
        </nav>
      </div>

      <div className="px-3 pb-2.5 md:hidden">
        <SearchBox />
      </div>

      <div className="hidden border-t border-line md:block">
        <div className="mx-auto flex max-w-7xl items-center gap-6 px-8 py-1.5">
          <nav aria-label="Điều hướng chính" className="flex flex-1 items-center gap-6">
            <ul className="flex items-center gap-5 text-sm font-medium">
              <li>
                <Link href="/" className="hover:text-lagoon hover:underline">
                  Trang chủ
                </Link>
              </li>
              <li>
                <MegaMenu />
              </li>
              <li>
                <Link href="/khuyen-mai" className="hover:text-lagoon hover:underline">
                  Khuyến mãi
                </Link>
              </li>
              <li>
                <Link href="/flash-sale" className="text-sale hover:underline">
                  Flash sale
                </Link>
              </li>
              <li>
                <Link href="/hang-moi" className="hover:text-lagoon hover:underline">
                  Hàng mới
                </Link>
              </li>
              <li>
                <Link href="/ho-tro/trung-tam-tro-giup" className="hover:text-lagoon hover:underline">
                  Hỗ trợ
                </Link>
              </li>
            </ul>
          </nav>
          <p className="ml-auto text-sm text-ink-soft">Miễn phí vận chuyển cho đơn từ 299.000₫</p>
        </div>
      </div>
    </header>
  );
}
