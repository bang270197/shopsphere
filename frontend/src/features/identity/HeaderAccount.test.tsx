import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getSession } from "@/lib/api";
import { setup, teardown } from "@/lib/api/testkit";
import { DEMO_USER } from "@/lib/mock/users";
import { HeaderAccount } from "./HeaderAccount";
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

beforeEach(() => {
  resetSigningOut();
  resetRouter("/");
});
afterEach(teardown);

describe("HeaderAccount", () => {
  it("offers sign-in and sign-up when signed out", async () => {
    await setup({ signedIn: false });
    render(<HeaderAccount />);
    expect(screen.getByRole("link", { name: /Đăng nhập/ })).toHaveAttribute("href", "/dang-nhap");
    expect(screen.getByText("Đăng nhập / Đăng ký")).toBeInTheDocument();
  });

  it("shows the name and a menu with Tài khoản, Địa chỉ and Đăng xuất when signed in", async () => {
    await setup();
    render(<HeaderAccount />);
    const trigger = await screen.findByRole("button", { name: new RegExp(DEMO_USER.name) });
    expect(trigger).toHaveAttribute("aria-expanded", "false");
    fireEvent.click(trigger);
    expect(trigger).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByRole("link", { name: "Tài khoản" })).toHaveAttribute("href", "/tai-khoan");
    expect(screen.getByRole("link", { name: "Đơn hàng của tôi" })).toHaveAttribute("href", "/don-hang");
    expect(screen.getByRole("link", { name: "Địa chỉ" })).toHaveAttribute("href", "/tai-khoan/dia-chi");
    expect(screen.getByRole("button", { name: "Đăng xuất" })).toBeInTheDocument();
  });

  it("closes on Escape and returns focus to the trigger", async () => {
    await setup();
    render(<HeaderAccount />);
    const trigger = await screen.findByRole("button", { name: new RegExp(DEMO_USER.name) });
    fireEvent.click(trigger);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("link", { name: "Tài khoản" })).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });

  it("signs out and goes home", async () => {
    await setup();
    render(<HeaderAccount />);
    fireEvent.click(await screen.findByRole("button", { name: new RegExp(DEMO_USER.name) }));
    fireEvent.click(screen.getByRole("button", { name: "Đăng xuất" }));
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/"));
    expect(await getSession()).toBeNull();
    expect(screen.getByRole("link", { name: /Đăng nhập/ })).toBeInTheDocument();
  });
});
