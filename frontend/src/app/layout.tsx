import type { Metadata } from "next";
import { Be_Vietnam_Pro, Bricolage_Grotesque } from "next/font/google";
import { SiteHeader } from "@/components/SiteHeader";
import { SiteFooter } from "@/components/SiteFooter";
import { ShopChrome } from "@/components/ShopChrome";
import "./globals.css";

const display = Bricolage_Grotesque({
  subsets: ["latin", "vietnamese"],
  variable: "--font-bricolage",
  display: "swap",
});

const body = Be_Vietnam_Pro({
  subsets: ["latin", "vietnamese"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-bevietnam",
  display: "swap",
});

const siteUrl = process.env.NEXT_PUBLIC_SITE_URL ?? "http://localhost:3000";

export const metadata: Metadata = {
  metadataBase: new URL(siteUrl),
  title: { default: "ShopSphere: mua sắm trực tuyến", template: "%s | ShopSphere" },
  description: "ShopSphere: mua sắm trực tuyến nhiều ngành hàng, giá rõ ràng, giao hàng toàn quốc.",
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    // suppressHydrationWarning (one level only): browser extensions (Grammarly, dark-mode, password
    // managers) add attributes to <html>/<body> before React hydrates. Bug 0005.
    <html lang="vi" className={`${display.variable} ${body.variable}`} suppressHydrationWarning>
      <body className="flex min-h-dvh flex-col antialiased" suppressHydrationWarning>
        <a
          href="#main"
          className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-50 focus:rounded-full focus:bg-ink focus:px-4 focus:py-2 focus:text-shell"
        >
          Bỏ qua và đến nội dung chính
        </a>
        <ShopChrome header={<SiteHeader />} footer={<SiteFooter />}>
          {children}
        </ShopChrome>
      </body>
    </html>
  );
}
