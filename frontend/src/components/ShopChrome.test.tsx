import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { ShopChrome } from "./ShopChrome";

const path = { current: "/" };
vi.mock("next/navigation", () => ({ usePathname: () => path.current }));

const renderAt = (pathname: string) => {
  path.current = pathname;
  return render(
    <ShopChrome header={<header>đầu trang cửa hàng</header>} footer={<footer>chân trang cửa hàng</footer>}>
      <p>nội dung</p>
    </ShopChrome>,
  );
};

describe("ShopChrome", () => {
  it("draws the storefront header, main and footer on shop pages", () => {
    renderAt("/gio-hang");
    expect(screen.getByText("đầu trang cửa hàng")).toBeInTheDocument();
    expect(screen.getByRole("main")).toHaveTextContent("nội dung");
    expect(screen.getByText("chân trang cửa hàng")).toBeInTheDocument();
  });

  it.each(["/admin", "/admin/don-hang", "/admin/dang-nhap"])("draws none of the customer chrome on %s", (pathname) => {
    renderAt(pathname);
    expect(screen.queryByText("đầu trang cửa hàng")).not.toBeInTheDocument();
    expect(screen.queryByText("chân trang cửa hàng")).not.toBeInTheDocument();
    expect(screen.queryByRole("main")).not.toBeInTheDocument();
    expect(screen.getByText("nội dung")).toBeInTheDocument();
  });

  it("keeps the chrome on a shop path that merely starts with admin", () => {
    renderAt("/administrator");
    expect(screen.getByText("đầu trang cửa hàng")).toBeInTheDocument();
  });
});
