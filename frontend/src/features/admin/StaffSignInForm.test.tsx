import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getSession } from "@/lib/api";
import { peekStaff } from "@/lib/api/staff";
import { setup, signInAsAdmin, teardown } from "@/lib/api/testkit";
import { DEMO_PASSWORD, DEMO_USER } from "@/lib/mock/users";
import { resetRouter, router } from "@/features/identity/testRouter";
import { StaffSignInForm } from "./StaffSignInForm";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => "/admin/dang-nhap" }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

beforeEach(() => resetRouter("/admin/dang-nhap"));
afterEach(teardown);

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const submit = () => fireEvent.click(screen.getByRole("button", { name: "Đăng nhập" }));

describe("StaffSignInForm", () => {
  it("has its own heading, an email field and a password field", async () => {
    await setup({ signedIn: false });
    render(<StaffSignInForm />);
    expect(screen.getByRole("heading", { level: 1, name: "Đăng nhập quản trị" })).toBeInTheDocument();
    expect(screen.getByLabelText("Email nhân viên")).toHaveAttribute("autocomplete", "username");
    expect(screen.getByLabelText("Mật khẩu")).toHaveAttribute("autocomplete", "current-password");
    expect(screen.getByRole("link", { name: "Về cửa hàng" })).toHaveAttribute("href", "/");
  });

  it("flags empty fields and focuses the first", async () => {
    await setup({ signedIn: false });
    render(<StaffSignInForm />);
    submit();
    const email = screen.getByLabelText("Email nhân viên");
    expect(email).toHaveAccessibleDescription("Nhập email nhân viên.");
    expect(screen.getByLabelText("Mật khẩu")).toHaveAccessibleDescription("Nhập mật khẩu.");
    expect(email).toHaveFocus();
    expect(peekStaff()).toBeNull();
  });

  it("signs the Admin in and goes to a safe next path", async () => {
    await setup({ signedIn: false });
    render(<StaffSignInForm next="/admin/don-hang" />);
    fill("Email nhân viên", "admin@shopsphere.vn");
    fill("Mật khẩu", "quantri123");
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin/don-hang"));
    expect(peekStaff()?.role).toBe("ADMIN");
  });

  it.each(["https://evil.example/admin", "//evil.example", "/tai-khoan", "/admin\\evil", "/admin/dang-nhap", "/administrator"])("ignores an unsafe next %s", async (next) => {
    await setup({ signedIn: false });
    render(<StaffSignInForm next={next} />);
    fill("Email nhân viên", "admin@shopsphere.vn");
    fill("Mật khẩu", "quantri123");
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin"));
  });

  it("lands a Staff account on its first permitted section when there is no next", async () => {
    await setup({ signedIn: false });
    render(<StaffSignInForm />);
    fill("Email nhân viên", "thuha@shopsphere.vn");
    fill("Mật khẩu", "nhanvien123");
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin"));
    expect(peekStaff()?.role).toBe("STAFF");
  });

  it("says the credentials are wrong without saying which part, and clears the password", async () => {
    await setup({ signedIn: false });
    render(<StaffSignInForm />);
    fill("Email nhân viên", "admin@shopsphere.vn");
    fill("Mật khẩu", "sai-mat-khau");
    submit();
    expect(await screen.findByRole("alert")).toHaveTextContent("Email hoặc mật khẩu không đúng.");
    expect(screen.getByLabelText("Mật khẩu")).toHaveValue("");
    expect(peekStaff()).toBeNull();
    expect(router.replace).not.toHaveBeenCalled();
  });

  it("refuses a deactivated account with 'Tài khoản đã bị vô hiệu hóa'", async () => {
    await setup({ signedIn: false });
    render(<StaffSignInForm />);
    fill("Email nhân viên", "thilan@shopsphere.vn");
    fill("Mật khẩu", "nhanvien123");
    submit();
    expect(await screen.findByRole("alert")).toHaveTextContent("Tài khoản đã bị vô hiệu hóa");
    expect(peekStaff()).toBeNull();
    expect(router.replace).not.toHaveBeenCalled();
  });

  it("refuses a customer's credentials: a customer account is not a staff account", async () => {
    await setup({ signedIn: false });
    render(<StaffSignInForm />);
    fill("Email nhân viên", DEMO_USER.email);
    fill("Mật khẩu", DEMO_PASSWORD);
    submit();
    expect(await screen.findByRole("alert")).toHaveTextContent("Email hoặc mật khẩu không đúng.");
    expect(peekStaff()).toBeNull();
    expect(await getSession()).toBeNull();
  });

  it("explains why the visitor was sent back (expired, deactivated)", async () => {
    await setup({ signedIn: false });
    const expired = render(<StaffSignInForm reason="het-han" />);
    expect(screen.getByRole("status")).toHaveTextContent("Phiên đăng nhập đã hết hạn");
    expired.unmount();
    render(<StaffSignInForm reason="vo-hieu" />);
    expect(screen.getByRole("status")).toHaveTextContent("Tài khoản đã bị vô hiệu hóa");
  });

  it("sends a staff member who is already signed in on instead of showing the form", async () => {
    await setup({ signedIn: false });
    await signInAsAdmin();
    render(<StaffSignInForm />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/admin"));
    expect(screen.queryByLabelText("Mật khẩu")).not.toBeInTheDocument();
  });

  it("does not treat a signed-in customer as signed in here", async () => {
    await setup();
    render(<StaffSignInForm />);
    expect(screen.getByLabelText("Mật khẩu")).toBeInTheDocument();
    expect(router.replace).not.toHaveBeenCalled();
  });
});
