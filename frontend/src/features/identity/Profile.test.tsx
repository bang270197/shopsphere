import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getProfile, signIn, signOut, signUp, updateProfile } from "@/lib/api";
import { setup, teardown } from "@/lib/api/testkit";
import { DEMO_USER } from "@/lib/mock/users";
import { ProfileEditForm } from "./ProfileEditForm";
import { ProfileView } from "./ProfileView";
import { resetRouter, router } from "./testRouter";

vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => "/tai-khoan/cap-nhat" }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

beforeEach(() => resetRouter("/tai-khoan/cap-nhat"));
afterEach(teardown);

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe("ProfileView", () => {
  it("shows the personal information, the member-since date and an edit link", async () => {
    await setup();
    render(<ProfileView />);
    expect(await screen.findByRole("heading", { name: "Thông tin cá nhân" })).toBeInTheDocument();
    expect(screen.getByText("Thành viên từ 02/11/2026")).toBeInTheDocument();
    const rows = screen.getByText("Họ và tên").closest("dl")!;
    expect(within(rows).getByText(DEMO_USER.name)).toBeInTheDocument();
    expect(within(rows).getByText(DEMO_USER.email)).toBeInTheDocument();
    expect(within(rows).getByText(DEMO_USER.phone)).toBeInTheDocument();
    expect(within(rows).getAllByText("Chưa cập nhật")).toHaveLength(2);
    expect(screen.getByRole("link", { name: "Cập nhật hồ sơ" })).toHaveAttribute("href", "/tai-khoan/cap-nhat");
  });

  it("shows gender and birth date once they are set", async () => {
    await setup();
    await updateProfile({ name: DEMO_USER.name, phone: DEMO_USER.phone, gender: "FEMALE", birthDate: "1995-03-20" });
    render(<ProfileView />);
    expect(await screen.findByText("Nữ")).toBeInTheDocument();
    expect(screen.getByText("20/03/1995")).toBeInTheDocument();
  });
});

describe("ProfileEditForm", () => {
  it("starts from the saved values with a read-only email and its note", async () => {
    await setup();
    render(<ProfileEditForm />);
    expect(await screen.findByLabelText("Họ và tên")).toHaveValue(DEMO_USER.name);
    const email = screen.getByLabelText("Email");
    expect(email).toHaveValue(DEMO_USER.email);
    expect(email).toHaveAttribute("readonly");
    expect(email).toHaveAccessibleDescription(/cần được xác minh/);
    expect(screen.getByLabelText("Số điện thoại")).toHaveValue(DEMO_USER.phone);
    expect(screen.getByRole("button", { name: "Lưu thay đổi" })).toBeInTheDocument();
  });

  it("saves, shows a success toast and stays on the page", async () => {
    await setup();
    render(<ProfileEditForm />);
    fill("Họ và tên", "Nguyễn Minh Anh Thư");
    fill("Giới tính", "FEMALE");
    fill("Ngày sinh", "1995-03-20");
    fireEvent.click(screen.getByRole("button", { name: "Lưu thay đổi" }));
    expect(await screen.findByText("Đã lưu thay đổi")).toBeInTheDocument();
    expect(await getProfile()).toMatchObject({ name: "Nguyễn Minh Anh Thư", gender: "FEMALE", birthDate: "1995-03-20", email: DEMO_USER.email });
    expect(router.push).not.toHaveBeenCalled();
    expect(screen.getByRole("link", { name: "Xem thông tin cá nhân" })).toHaveAttribute("href", "/tai-khoan");
  });

  it("flags invalid fields with errors tied to them and saves nothing", async () => {
    await setup();
    render(<ProfileEditForm />);
    fill("Họ và tên", "");
    fill("Số điện thoại", "123");
    fireEvent.click(screen.getByRole("button", { name: "Lưu thay đổi" }));
    expect(screen.getByLabelText("Họ và tên")).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByLabelText("Họ và tên")).toHaveFocus();
    expect(screen.getByLabelText("Số điện thoại")).toHaveAccessibleDescription(/10 chữ số/);
    expect((await getProfile()).name).toBe(DEMO_USER.name);
    expect(screen.queryByText("Đã lưu thay đổi")).not.toBeInTheDocument();
  });

  it("rejects a phone number that belongs to another account", async () => {
    await setup();
    render(<ProfileEditForm />);
    // Another account takes this number first.
    await signOut();
    await signUp({ name: "Người Khác", email: "khac@example.vn", phone: "0933333333", password: "matkhau123" });
    await signOut();
    await signIn({ identifier: DEMO_USER.email, password: "matkhau123" });
    fill("Số điện thoại", "0933333333");
    fireEvent.click(screen.getByRole("button", { name: "Lưu thay đổi" }));
    await waitFor(() => expect(screen.getByLabelText("Số điện thoại")).toHaveAttribute("aria-invalid", "true"));
    expect(screen.getByLabelText("Số điện thoại")).toHaveAccessibleDescription(/đã được đăng ký/);
  });

  it("cancels straight away when nothing changed", async () => {
    await setup();
    render(<ProfileEditForm />);
    fireEvent.click(await screen.findByRole("button", { name: "Hủy" }));
    expect(router.push).toHaveBeenCalledWith("/tai-khoan");
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("warns before cancelling typed changes and lets the customer stay or leave", async () => {
    await setup();
    render(<ProfileEditForm />);
    fill("Họ và tên", "Tên Mới");
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));
    const dialog = await screen.findByRole("dialog", { name: "Thay đổi chưa được lưu" });
    expect(router.push).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Ở lại chỉnh sửa" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(screen.getByLabelText("Họ và tên")).toHaveValue("Tên Mới");
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Rời đi, không lưu" }));
    expect(router.push).toHaveBeenCalledWith("/tai-khoan");
    expect((await getProfile()).name).toBe(DEMO_USER.name);
  });

  it("holds an in-app link click while changes are unsaved, and asks the browser before unloading", async () => {
    await setup();
    render(
      <>
        <a href="/gio-hang">Giỏ hàng</a>
        <ProfileEditForm />
      </>,
    );
    const unload = new Event("beforeunload", { cancelable: true });
    window.dispatchEvent(unload);
    expect(unload.defaultPrevented).toBe(false);

    fill("Họ và tên", "Tên Mới");
    const again = new Event("beforeunload", { cancelable: true });
    window.dispatchEvent(again);
    expect(again.defaultPrevented).toBe(true);

    fireEvent.click(screen.getByRole("link", { name: "Giỏ hàng" }));
    expect(await screen.findByRole("dialog", { name: "Thay đổi chưa được lưu" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Rời đi, không lưu" }));
    expect(router.push).toHaveBeenCalledWith("/gio-hang");
  });

  it("does not warn again after saving", async () => {
    await setup();
    render(<ProfileEditForm />);
    fill("Họ và tên", "Tên Mới");
    fireEvent.click(screen.getByRole("button", { name: "Lưu thay đổi" }));
    await screen.findByText("Đã lưu thay đổi");
    const unload = new Event("beforeunload", { cancelable: true });
    window.dispatchEvent(unload);
    expect(unload.defaultPrevented).toBe(false);
  });
});
