import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CART_STORAGE_KEY } from "@/features/cart/cartStore";
import { getSession } from "@/lib/api";
import { SESSION_TTL_MS } from "@/lib/api/accountRules";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import { DEMO_USER } from "@/lib/mock/users";
import { AccountShell } from "./AccountShell";
import { resetSigningOut } from "./signOutFlow";
import { pathnameRef, resetRouter, router } from "./testRouter";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => pathnameRef.current }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

let fx: Fixture;
beforeEach(() => {
  resetSigningOut();
  resetRouter("/tai-khoan");
  window.localStorage.clear();
});
afterEach(teardown);

describe("AccountShell", () => {
  it("sends a visitor without a session to sign-in, carrying the path as next", async () => {
    fx = await setup({ signedIn: false });
    resetRouter("/tai-khoan/dia-chi");
    render(
      <AccountShell>
        <p>nội dung</p>
      </AccountShell>,
    );
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/dang-nhap?next=%2Ftai-khoan%2Fdia-chi"));
    expect(screen.queryByText("nội dung")).not.toBeInTheDocument();
  });

  it("shows the menu with the four entries and the signed-in name", async () => {
    fx = await setup();
    render(
      <AccountShell>
        <p>nội dung</p>
      </AccountShell>,
    );
    expect(await screen.findByText("nội dung")).toBeInTheDocument();
    expect(screen.getByText(DEMO_USER.name)).toBeInTheDocument();
    const nav = screen.getByRole("navigation", { name: "Tài khoản" });
    expect(screen.getByRole("link", { name: "Thông tin cá nhân" })).toHaveAttribute("href", "/tai-khoan");
    expect(screen.getByRole("link", { name: "Cập nhật hồ sơ" })).toHaveAttribute("href", "/tai-khoan/cap-nhat");
    expect(screen.getByRole("link", { name: "Địa chỉ giao hàng" })).toHaveAttribute("href", "/tai-khoan/dia-chi");
    expect(screen.getByRole("link", { name: "Đơn hàng của tôi" })).toHaveAttribute("href", "/don-hang");
    expect(nav.querySelectorAll("a")).toHaveLength(4);
    expect(screen.getByRole("link", { name: "Thông tin cá nhân" })).toHaveAttribute("aria-current", "page");
    expect(screen.getAllByRole("button", { name: "Đăng xuất" }).length).toBeGreaterThan(0);
  });

  it("marks the current page in the menu", async () => {
    fx = await setup();
    resetRouter("/tai-khoan/cap-nhat");
    render(<AccountShell>x</AccountShell>);
    expect(await screen.findByRole("link", { name: "Cập nhật hồ sơ" })).toHaveAttribute("aria-current", "page");
    expect(screen.getByRole("link", { name: "Thông tin cá nhân" })).not.toHaveAttribute("aria-current");
  });

  it("signing out clears the session, keeps the cart and goes home instead of bouncing to sign-in", async () => {
    fx = await setup();
    window.localStorage.setItem(CART_STORAGE_KEY, JSON.stringify([{ productId: "p010", quantity: 2 }]));
    render(<AccountShell>x</AccountShell>);
    fireEvent.click((await screen.findAllByRole("button", { name: "Đăng xuất" }))[0]);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/"));
    expect(await getSession()).toBeNull();
    expect(JSON.parse(window.localStorage.getItem(CART_STORAGE_KEY)!)).toEqual([{ productId: "p010", quantity: 2 }]);
    await new Promise((r) => setTimeout(r, 20));
    expect(router.replace).not.toHaveBeenCalledWith(expect.stringContaining("/dang-nhap"));
  });

  it("an expired session turns into a redirect to sign-in with the current path", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      fx = await setup();
      resetRouter("/tai-khoan/cap-nhat");
      render(<AccountShell>nội dung</AccountShell>);
      expect(screen.getByText("nội dung")).toBeInTheDocument();
      fx.at(SESSION_TTL_MS + 1000);
      await act(async () => {
        await vi.advanceTimersByTimeAsync(SESSION_TTL_MS + 1000);
      });
      expect(router.replace).toHaveBeenCalledWith("/dang-nhap?next=%2Ftai-khoan%2Fcap-nhat");
    } finally {
      vi.useRealTimers();
    }
  });
});
