import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { deleteAddress, listAddresses } from "@/lib/api";
import { setup, teardown } from "@/lib/api/testkit";
import { AddressBookPage } from "./AddressBookPage";

afterEach(teardown);

const cards = () => screen.getAllByTestId("address-card");

async function addAddress(values: Record<string, string>) {
  fireEvent.click(screen.getAllByRole("button", { name: /Thêm địa chỉ mới/ })[0]);
  const dialog = await screen.findByRole("dialog");
  fireEvent.change(within(dialog).getByLabelText("Họ và tên"), { target: { value: values.recipient } });
  fireEvent.change(within(dialog).getByLabelText("Số điện thoại"), { target: { value: values.phone } });
  fireEvent.change(within(dialog).getByLabelText("Tỉnh/Thành phố"), { target: { value: "da-nang" } });
  fireEvent.change(within(dialog).getByLabelText("Quận/Huyện"), { target: { value: "hai-chau" } });
  fireEvent.change(within(dialog).getByLabelText("Phường/Xã"), { target: { value: "thach-thang" } });
  fireEvent.change(within(dialog).getByLabelText("Địa chỉ cụ thể"), { target: { value: values.street } });
  fireEvent.click(within(dialog).getByRole("button", { name: "Lưu địa chỉ" }));
}

describe("AddressBookPage", () => {
  it("lists the saved addresses with the default first and badged", async () => {
    await setup();
    render(<AddressBookPage />);
    expect(await screen.findByRole("heading", { name: "Địa chỉ giao hàng" })).toBeInTheDocument();
    expect(cards()).toHaveLength(2);
    expect(within(cards()[0]).getByText("Mặc định")).toBeInTheDocument();
    expect(within(cards()[1]).queryByText("Mặc định")).not.toBeInTheDocument();
  });

  it("adds an address through the shared dialog and validates it with the same rules", async () => {
    await setup();
    render(<AddressBookPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Thêm địa chỉ mới" }));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Lưu địa chỉ" }));
    expect(screen.getByText(/Có \d+ thông tin chưa hợp lệ/)).toBeInTheDocument();
    expect(screen.getByLabelText("Số điện thoại")).toHaveAccessibleDescription(/Nhập số điện thoại người nhận/);
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));

    await addAddress({ recipient: "Trần Văn B", phone: "0912345678", street: "25 Bạch Đằng" });
    expect(await screen.findByText("Đã thêm địa chỉ mới")).toBeInTheDocument();
    await waitFor(() => expect(cards()).toHaveLength(3));
    expect((await listAddresses()).map((a) => a.recipient)).toContain("Trần Văn B");
  });

  it("edits an address", async () => {
    await setup();
    render(<AddressBookPage />);
    fireEvent.click((await screen.findAllByRole("button", { name: /^Sửa địa chỉ/ }))[1]);
    const dialog = await screen.findByRole("dialog", { name: "Sửa địa chỉ giao hàng" });
    fireEvent.change(within(dialog).getByLabelText("Họ và tên"), { target: { value: "Lê Thị C" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Lưu thay đổi" }));
    expect(await screen.findByText("Đã cập nhật địa chỉ")).toBeInTheDocument();
    expect((await listAddresses()).map((a) => a.recipient)).toContain("Lê Thị C");
  });

  it("makes another address the default", async () => {
    await setup();
    render(<AddressBookPage />);
    fireEvent.click(await screen.findByRole("button", { name: /làm mặc định/ }));
    await waitFor(() => expect(within(cards()[0]).getByText("Văn phòng")).toBeInTheDocument());
    expect(within(cards()[0]).getByText("Mặc định")).toBeInTheDocument();
    expect((await listAddresses()).filter((a) => a.isDefault)).toHaveLength(1);
  });

  it("deleting the default address promotes another one", async () => {
    await setup();
    render(<AddressBookPage />);
    fireEvent.click((await screen.findAllByRole("button", { name: /^Xóa địa chỉ/ }))[0]);
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent("Một địa chỉ khác sẽ trở thành mặc định");
    fireEvent.click(within(dialog).getByRole("button", { name: "Xóa địa chỉ" }));
    await waitFor(() => expect(cards()).toHaveLength(1));
    expect(within(cards()[0]).getByText("Mặc định")).toBeInTheDocument();
  });

  it("lets the customer delete the last address and then shows the empty state", async () => {
    await setup();
    render(<AddressBookPage />);
    for (let remaining = 2; remaining > 0; remaining--) {
      fireEvent.click((await screen.findAllByRole("button", { name: /^Xóa địa chỉ/ }))[0]);
      fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Xóa địa chỉ" }));
      await waitFor(() => expect(screen.queryAllByTestId("address-card")).toHaveLength(remaining - 1));
    }
    expect(await screen.findByText("Bạn chưa có địa chỉ giao hàng nào")).toBeInTheDocument();
    expect(await listAddresses()).toEqual([]);
    expect(screen.getByRole("button", { name: "Thêm địa chỉ mới" })).toBeInTheDocument();
  });

  it("the first address of a new book becomes the default", async () => {
    await setup();
    for (const a of await listAddresses()) {
      await deleteAddress(a.id);
    }
    render(<AddressBookPage />);
    await addAddress({ recipient: "Trần Văn B", phone: "0912345678", street: "25 Bạch Đằng" });
    await waitFor(() => expect(cards()).toHaveLength(1));
    expect(within(cards()[0]).getByText("Mặc định")).toBeInTheDocument();
  });
});
