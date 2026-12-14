import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getProfile, getSession } from "@/lib/api";
import { DB_STORAGE_KEY } from "@/lib/api/mockDb";
import { setup, teardown, type Fixture } from "@/lib/api/testkit";
import { DEMO_USER } from "@/lib/mock/users";
import { SignUpForm } from "./SignUpForm";
import { resetRouter, router } from "./testRouter";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => "/dang-ky" }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

let fx: Fixture;
beforeEach(async () => {
  resetRouter("/dang-ky");
  fx = await setup({ signedIn: false });
});
afterEach(teardown);

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });
const submit = () => fireEvent.click(screen.getByRole("button", { name: "Đăng ký" }));
function fillValid(overrides: Partial<Record<string, string>> = {}) {
  const v = { "Họ và tên": "Trần Văn B", Email: "van.b@example.vn", "Số điện thoại": "0912345678", "Mật khẩu": "matkhau-moi1", "Nhập lại mật khẩu": "matkhau-moi1", ...overrides };
  for (const [label, value] of Object.entries(v)) fill(label, value!);
  fireEvent.click(screen.getByLabelText(/Tôi đồng ý với/));
}

describe("SignUpForm", () => {
  it("has every field with the right autocomplete and links the terms to the support pages", () => {
    render(<SignUpForm />);
    expect(screen.getByLabelText("Họ và tên")).toHaveAttribute("autocomplete", "name");
    expect(screen.getByLabelText("Email")).toHaveAttribute("autocomplete", "email");
    expect(screen.getByLabelText("Số điện thoại")).toHaveAttribute("autocomplete", "tel");
    expect(screen.getByLabelText("Mật khẩu")).toHaveAttribute("autocomplete", "new-password");
    expect(screen.getByLabelText("Nhập lại mật khẩu")).toHaveAttribute("autocomplete", "new-password");
    expect(screen.getByRole("link", { name: "Điều khoản" })).toHaveAttribute("href", "/ho-tro/dieu-khoan-su-dung");
    expect(screen.getByRole("link", { name: "Chính sách bảo mật" })).toHaveAttribute("href", "/ho-tro/chinh-sach-bao-mat");
  });

  it("validates a field when it loses focus, with the error tied to the field", () => {
    render(<SignUpForm />);
    const email = screen.getByLabelText("Email");
    fireEvent.change(email, { target: { value: "khong-hop-le" } });
    expect(email).not.toHaveAttribute("aria-invalid");
    fireEvent.blur(email);
    expect(email).toHaveAttribute("aria-invalid", "true");
    expect(email).toHaveAccessibleDescription(/Email chưa đúng định dạng/);
    fireEvent.change(email, { target: { value: "van.b@example.vn" } });
    expect(email).not.toHaveAttribute("aria-invalid");
  });

  it("shows a strength hint in words as the password changes", () => {
    render(<SignUpForm />);
    const hint = screen.getByTestId("password-strength");
    expect(hint).toHaveTextContent("chưa nhập");
    fill("Mật khẩu", "abc");
    expect(hint).toHaveTextContent("Độ mạnh: Yếu");
    fill("Mật khẩu", "abcdefgh12");
    expect(hint).toHaveTextContent("Độ mạnh: Trung bình");
    fill("Mật khẩu", "Abcdefgh1234!");
    expect(hint).toHaveTextContent("Độ mạnh: Mạnh");
  });

  it("flags every invalid field on submit, focuses the first and creates nothing", async () => {
    render(<SignUpForm />);
    submit();
    expect(screen.getByLabelText("Họ và tên")).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByLabelText("Họ và tên")).toHaveFocus();
    expect(screen.getByLabelText("Số điện thoại")).toHaveAccessibleDescription(/Nhập số điện thoại/);
    expect(screen.getByLabelText("Mật khẩu")).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByLabelText(/Tôi đồng ý với/)).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByLabelText(/Tôi đồng ý với/)).toHaveAccessibleDescription(/cần đồng ý/);
    expect(await getSession()).toBeNull();
  });

  it("rejects a confirmation that does not match", () => {
    render(<SignUpForm />);
    fillValid({ "Nhập lại mật khẩu": "khac-hoan-toan2" });
    submit();
    expect(screen.getByLabelText("Nhập lại mật khẩu")).toHaveAccessibleDescription("Mật khẩu nhập lại chưa khớp.");
    expect(router.replace).not.toHaveBeenCalled();
  });

  it("requires the terms checkbox", () => {
    render(<SignUpForm />);
    fillValid();
    fireEvent.click(screen.getByLabelText(/Tôi đồng ý với/));
    submit();
    expect(screen.getByLabelText(/Tôi đồng ý với/)).toHaveAttribute("aria-invalid", "true");
  });

  it("creates the account, signs in and goes to the safe next path", async () => {
    render(<SignUpForm next="/thanh-toan" />);
    fillValid();
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/thanh-toan"));
    expect((await getSession())?.name).toBe("Trần Văn B");
    expect((await getProfile()).email).toBe("van.b@example.vn");
    expect(fx.storage.getItem(DB_STORAGE_KEY)).not.toContain("matkhau-moi1");
  });

  it("goes to the account page without a next, and ignores an unsafe one", async () => {
    const { unmount } = render(<SignUpForm next="//evil.example" />);
    fillValid();
    submit();
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/tai-khoan"));
    unmount();
  });

  it("turns a taken email into a field error", async () => {
    render(<SignUpForm />);
    fillValid({ Email: DEMO_USER.email });
    submit();
    const email = screen.getByLabelText("Email");
    await waitFor(() => expect(email).toHaveAttribute("aria-invalid", "true"));
    expect(email).toHaveAccessibleDescription(/Email này đã được đăng ký/);
    expect(email).toHaveFocus();
    expect(await getSession()).toBeNull();
    fill("Email", "moi@example.vn");
    expect(email).not.toHaveAttribute("aria-invalid");
  });

  it("turns a taken phone into a field error", async () => {
    render(<SignUpForm />);
    fillValid({ "Số điện thoại": DEMO_USER.phone });
    submit();
    const phone = screen.getByLabelText("Số điện thoại");
    await waitFor(() => expect(phone).toHaveAttribute("aria-invalid", "true"));
    expect(phone).toHaveAccessibleDescription(/Số điện thoại này đã được đăng ký/);
  });

  it("sends a signed-in visitor on instead of showing the form", async () => {
    await setup();
    render(<SignUpForm />);
    await waitFor(() => expect(router.replace).toHaveBeenCalledWith("/tai-khoan"));
    expect(screen.queryByLabelText("Nhập lại mật khẩu")).not.toBeInTheDocument();
  });

  it("links to sign-in and keeps the destination", () => {
    render(<SignUpForm next="/thanh-toan" />);
    expect(screen.getByRole("link", { name: "Đăng nhập" })).toHaveAttribute("href", "/dang-nhap?next=%2Fthanh-toan");
  });
});
