import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getSession } from "@/lib/api";
import { setup, teardown } from "@/lib/api/testkit";
import { DEMO_PASSWORD, DEMO_USER } from "@/lib/mock/users";
import { SignInForm } from "./SignInForm";
import { resetRouter, router } from "./testRouter";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => "/dang-nhap" }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

beforeEach(() => resetRouter("/dang-nhap"));
afterEach(teardown);

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const submit = () => fireEvent.click(screen.getByRole("button", { name: "Đăng nhập" }));

describe("SignInForm", () => {
  it("has the sign-in fields with the right autocomplete and no temporary banner", async () => {
    await setup({ signedIn: false });
    render(<SignInForm />);
    expect(screen.getByLabelText("Email hoặc số điện thoại")).toHaveAttribute("autocomplete", "username");
    expect(screen.getByLabelText("Mật khẩu")).toHaveAttribute("autocomplete", "current-password");
    expect(screen.queryByText(/tạm thời/)).not.toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1, name: "Đăng nhập" })).toBeInTheDocument();
  });

  it("shows and hides the password", async () => {
    await setup({ signedIn: false });
    render(<SignInForm />);
    const password = screen.getByLabelText("Mật khẩu");
    expect(password).toHaveAttribute("type", "password");
    fireEvent.click(screen.getByRole("button", { name: "Hiện mật khẩu" }));
    expect(password).toHaveAttribute("type", "text");
    fireEvent.click(screen.getByRole("button", { name: "Ẩn mật khẩu" }));
    expect(password).toHaveAttribute("type", "password");
  });

  it("flags empty fields, ties each error to its field and focuses the first", async () => {
    await setup({ signedIn: false });
    render(<SignInForm />);
    submit();
    const identifier = screen.getByLabelText("Email hoặc số điện thoại");
    expect(identifier).toHaveAttribute("aria-invalid", "true");
    expect(identifier).toHaveAccessibleDescription("Nhập email hoặc số điện thoại.");
    expect(screen.getByLabelText("Mật khẩu")).toHaveAccessibleDescription("Nhập mật khẩu.");
    expect(identifier).toHaveFocus();
    expect(await getSession()).toBeNull();
  });

  it("signs in with an email and goes to the safe next path", async () => {
    await setup({ signedIn: false });
    render(<SignInForm next="/thanh-toan" />);
    fill("Email hoặc số điện thoại", DEMO_USER.email);
    fill("Mật khẩu", DEMO_PASSWORD);
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/thanh-toan"));
    expect((await getSession())?.name).toBe(DEMO_USER.name);
  });

  it("signs in with a phone number and defaults to the account page", async () => {
    await setup({ signedIn: false });
    render(<SignInForm />);
    fill("Email hoặc số điện thoại", "0901 234 567");
    fill("Mật khẩu", DEMO_PASSWORD);
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/tai-khoan"));
  });

  it.each(["https://evil.example", "//evil.example", "/\\evil.example", "javascript:alert(1)", "/dang-nhap"])("ignores the unsafe next %j", async (next) => {
    await setup({ signedIn: false });
    render(<SignInForm next={next} />);
    fill("Email hoặc số điện thoại", DEMO_USER.email);
    fill("Mật khẩu", DEMO_PASSWORD);
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/tai-khoan"));
    expect(router.replace).toHaveBeenCalledTimes(1);
  });

  it("answers a wrong password with the generic message, keeps the identifier and clears the password", async () => {
    await setup({ signedIn: false });
    render(<SignInForm />);
    fill("Email hoặc số điện thoại", DEMO_USER.email);
    fill("Mật khẩu", "sai-mat-khau1");
    submit();
    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("Email/số điện thoại hoặc mật khẩu không đúng.");
    expect(alert).toHaveFocus();
    expect(screen.getByLabelText("Email hoặc số điện thoại")).toHaveValue(DEMO_USER.email);
    expect(screen.getByLabelText("Mật khẩu")).toHaveValue("");
    expect(router.replace).not.toHaveBeenCalled();
    expect(await getSession()).toBeNull();
  });

  it("gives the same message for an unknown account", async () => {
    await setup({ signedIn: false });
    render(<SignInForm />);
    fill("Email hoặc số điện thoại", "ai-do@example.vn");
    fill("Mật khẩu", DEMO_PASSWORD);
    submit();
    expect(await screen.findByRole("alert")).toHaveTextContent("Email/số điện thoại hoặc mật khẩu không đúng.");
  });

  it("sends a signed-in visitor on instead of showing the form", async () => {
    await setup();
    render(<SignInForm next="/thanh-toan" />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/thanh-toan"));
    expect(screen.queryByLabelText("Mật khẩu")).not.toBeInTheDocument();
  });

  it("sends a signed-in visitor to the account page when there is no next", async () => {
    await setup();
    render(<SignInForm />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/tai-khoan"));
  });

  it("links to sign-up and keeps the destination", async () => {
    await setup({ signedIn: false });
    render(<SignInForm next="/thanh-toan" />);
    expect(screen.getByRole("link", { name: "Đăng ký" })).toHaveAttribute("href", "/dang-ky?next=%2Fthanh-toan");
  });
});
