import Link from "next/link";
import { Logo } from "./Logo";

const COLUMNS = [
  {
    title: "Về ShopSphere",
    links: [
      { href: "/ve-chung-toi", label: "Giới thiệu" },
      { href: "/khuyen-mai", label: "Khuyến mãi" },
      { href: "/hang-moi", label: "Hàng mới về" },
    ],
  },
  {
    title: "Hỗ trợ khách hàng",
    links: [
      { href: "/ho-tro/trung-tam-tro-giup", label: "Trung tâm trợ giúp" },
      { href: "/ho-tro/huong-dan-mua-hang", label: "Hướng dẫn mua hàng" },
      { href: "/ho-tro/van-chuyen-giao-hang", label: "Vận chuyển và giao hàng" },
      { href: "/don-hang", label: "Tra cứu đơn hàng" },
    ],
  },
  {
    title: "Chính sách",
    links: [
      { href: "/ho-tro/huy-don-hang", label: "Hủy đơn hàng và hoàn tiền" },
      { href: "/ho-tro/dieu-khoan-su-dung", label: "Điều khoản sử dụng" },
      { href: "/ho-tro/chinh-sach-bao-mat", label: "Chính sách bảo mật" },
    ],
  },
];

const PAYMENTS = ["COD", "Chuyển khoản / QR", "Ví điện tử", "Thẻ"];

export function SiteFooter() {
  return (
    <footer className="bg-ink text-shell">
      <div className="mx-auto grid max-w-7xl gap-8 px-5 py-10 md:grid-cols-[1.3fr_repeat(3,1fr)] md:px-8">
        <div>
          <Logo />
          <p className="mt-3 max-w-[34ch] text-sm text-shell/70">
            Mua sắm trực tuyến cho cả nhà: nhiều ngành hàng, giá rõ ràng, giao tận nơi.
          </p>
          <address className="mt-4 space-y-1 text-sm not-italic text-shell/70">
            <p>Hotline: 1900 6868 (8:00 đến 22:00)</p>
            <p>Email: hotro@shopsphere.vn</p>
            <p>Quận 1, TP. Hồ Chí Minh</p>
          </address>
        </div>
        {COLUMNS.map((column) => (
          <nav key={column.title} aria-label={column.title}>
            <h2 className="font-display text-base font-semibold">{column.title}</h2>
            <ul className="mt-3 space-y-2 text-sm text-shell/70">
              {column.links.map((link) => (
                <li key={link.href}>
                  <Link href={link.href} className="hover:text-shell hover:underline">
                    {link.label}
                  </Link>
                </li>
              ))}
            </ul>
          </nav>
        ))}
      </div>
      <div className="border-t border-shell/15">
        <div className="mx-auto flex max-w-7xl flex-col gap-3 px-5 py-4 text-sm text-shell/70 md:flex-row md:items-center md:justify-between md:px-8">
          <ul aria-label="Phương thức thanh toán" className="flex flex-wrap gap-2">
            {PAYMENTS.map((p) => (
              <li key={p} className="rounded-sm border border-shell/25 px-2 py-0.5 text-xs text-shell">
                {p}
              </li>
            ))}
          </ul>
          <p>© 2026 ShopSphere. Bảo lưu mọi quyền.</p>
        </div>
      </div>
    </footer>
  );
}
