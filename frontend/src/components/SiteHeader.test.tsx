import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { SiteHeader } from "./SiteHeader";

vi.mock("next/navigation", () => ({
  usePathname: () => "/",
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), refresh: vi.fn() }),
}));
vi.mock("./MegaMenu", () => ({ MegaMenu: () => null }));
vi.mock("./MobileDrawer", () => ({ MobileDrawer: () => null }));
vi.mock("@/features/identity/HeaderAccount", () => ({ HeaderAccount: () => null }));
vi.mock("@/features/cart/CartBadge", () => ({ CartBadge: () => null }));

// Regression guard for bug 0004: at 320px the mobile header row (drawer + logo + account + cart) was ~10px
// wider than the viewport. jsdom has no layout, so this pins the narrow-screen tightening classes; the real
// scrollWidth check was done in a browser (see docs/bug-0004-horizontal-scroll-at-320px-header).
describe("SiteHeader at very narrow widths", () => {
  it("tightens the mobile row below 360px so it fits a 320px viewport", () => {
    render(<SiteHeader />);
    const row = screen.getByRole("navigation", { name: "Tài khoản và giỏ hàng" }).parentElement!;
    expect(row).toHaveClass("max-[359px]:px-2", "max-[359px]:gap-1");
    expect(screen.getByRole("navigation", { name: "Tài khoản và giỏ hàng" })).toHaveClass("max-[359px]:gap-0");
  });
});
