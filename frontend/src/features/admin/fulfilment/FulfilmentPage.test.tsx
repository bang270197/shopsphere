import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pathnameRef, resetRouter, router } from "@/features/identity/testRouter";
import { FORBIDDEN_FEATURES, RAW_CODES } from "@/features/order/orderTestKit";
import { OrderPage } from "@/features/order/OrderPage";
import { TrackingPage } from "@/features/order/TrackingPage";
import { listAddresses } from "@/lib/api/identity";
import { listInventory, listStockMovements } from "@/lib/api/inventoryAdmin";
import { readDb, writeDb } from "@/lib/api/mockDb";
import { INVENTORY_CHECK_LATENCY_MS } from "@/lib/api/orderEngine";
import { advanceOrder, getOrder, placeOrder, reportPaymentResult } from "@/lib/api/orders";
import { setup, signInAsAdmin, signInAsStaff, teardown, type Fixture } from "@/lib/api/testkit";
import type { Order, PaymentMethod } from "@/lib/models/order";
import { FulfilmentPage } from "./FulfilmentPage";

const search = { current: new URLSearchParams() };
vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => pathnameRef.current, useSearchParams: () => search.current }));
vi.mock("next/link", () => ({
  default: ({ href, children, replace: _r, scroll: _s, ...rest }: { href: string; children: React.ReactNode; replace?: boolean; scroll?: boolean }) => {
    void _r;
    void _s;
    return (
      <a href={href} {...rest}>
        {children}
      </a>
    );
  },
}));
vi.mock("next/image", () => ({ default: () => null }));

const LONG = { timeout: 4000 };
let fx: Fixture;
beforeEach(async () => {
  resetRouter("/admin/xu-ly-giao-hang");
  search.current = new URLSearchParams();
  fx = await setup();
});
afterEach(teardown);

async function place(method: PaymentMethod = "COD"): Promise<Order> {
  const [address] = await listAddresses();
  const o = await placeOrder({ lines: [{ productId: "p004", quantity: 2 }, { productId: "p014", quantity: 1 }], addressId: address.id, paymentMethod: method });
  fx.advance(INVENTORY_CHECK_LATENCY_MS);
  const got = await getOrder(o.code);
  if (method === "MOCK_PAYMENT") await reportPaymentResult(o.code, "success");
  return got;
}

async function open(as: "admin" | "staff", tab?: string) {
  await (as === "admin" ? signInAsAdmin() : signInAsStaff());
  search.current = new URLSearchParams(tab ? `tab=${tab}` : "");
  render(<FulfilmentPage />);
  await screen.findByRole("navigation", { name: "Các bước xử lý giao hàng" }, LONG);
}
const rows = () => screen.queryAllByRole("listitem").filter((li) => li.hasAttribute("data-order"));
const rowOf = (code: string) => rows().find((r) => r.getAttribute("data-order") === code)!;
const buttonIn = (row: HTMLElement, name: string) => within(row).queryByRole("button", { name });
const count = (tab: string) => screen.getByTestId(`count-${tab}`).textContent;
const dialog = () => screen.getByRole("dialog");
const fill = (name: RegExp | string, value: string) => fireEvent.change(within(dialog()).getByLabelText(name), { target: { value } });

async function handover(code: string, patch: { carrier?: string; tracking?: string; date?: string; note?: string } = {}) {
  fireEvent.click(buttonIn(rowOf(code), "Xác nhận bàn giao")!);
  await screen.findByRole("dialog");
  fill(/^Đơn vị vận chuyển/, patch.carrier ?? "SS Express (mô phỏng)");
  fill(/^Mã vận đơn/, patch.tracking ?? "SSX-0001");
  if (patch.date) fill(/^Ngày dự kiến giao/, patch.date);
  if (patch.note) fill(/^Ghi chú nội bộ/, patch.note);
  fireEvent.click(within(dialog()).getByRole("button", { name: "Xác nhận bàn giao" }));
}

describe("the board", () => {
  it("shows four tabs with live counts, and the first tab lists confirmed orders oldest first", async () => {
    await signInAsStaff();
    const a = await place("COD");
    fx.advance(30 * 60_000);
    const b = await place("MOCK_PAYMENT");
    await open("staff");
    expect(screen.getByRole("link", { name: /Cần chuẩn bị/ })).toHaveAttribute("aria-current", "page");
    for (const [tab, label] of [["prepare", "Cần chuẩn bị"], ["processing", "Đang chuẩn bị"], ["shipping", "Đang giao"], ["recent", "Hoàn thành gần đây"]]) {
      expect(screen.getByRole("link", { name: new RegExp(label) })).toHaveAttribute("data-tab", tab);
    }
    await waitFor(() => expect(rows().length).toBeGreaterThan(0), LONG);
    const codes = rows().map((r) => r.getAttribute("data-order"));
    expect(codes.indexOf(a.code)).toBeLessThan(codes.indexOf(b.code));
    expect(count("prepare")).toBe("2");
    expect(count("processing")).toBe("0");
  });

  it("each card shows the waiting time, customer, city, items, the payment method and payment status apart from the order status", async () => {
    await signInAsStaff();
    const cod = await place("COD");
    const online = await place("MOCK_PAYMENT");
    fx.advance(2 * 3_600_000 + 15 * 60_000);
    await open("staff");
    await waitFor(() => expect(rows()).toHaveLength(2), LONG);
    const codRow = rowOf(cod.code);
    expect(within(codRow).getByTestId("waiting")).toHaveTextContent(/2 giờ 1\d phút/);
    expect(codRow.querySelector('[data-cell="customer"]')!.textContent).toContain("Nguyễn Minh Anh");
    expect(codRow.querySelector('[data-cell="city"]')!.textContent).toMatch(/Giao đến:/);
    expect(codRow.querySelector('[data-cell="items"]')!.textContent).toMatch(/và 1 sản phẩm khác/);
    expect(within(codRow).getByText("Đã xác nhận")).toBeInTheDocument();
    expect(within(codRow).getByText("Chờ thanh toán")).toBeInTheDocument();
    expect(within(codRow).getByText("COD")).toBeInTheDocument();
    const onlineRow = rowOf(online.code);
    expect(within(onlineRow).getByText("Thanh toán thành công")).toBeInTheDocument();
    expect(within(onlineRow).getByText("Trực tuyến (mô phỏng)")).toBeInTheDocument();
    expect(within(codRow).getByRole("link", { name: `Xem chi tiết đơn hàng ${cod.code}` })).toHaveAttribute("href", `/admin/don-hang/${cod.code}`);
  });

  it("a Mock order still waiting for payment is not in any tab", async () => {
    await signInAsStaff();
    const [address] = await listAddresses();
    const o = await placeOrder({ lines: [{ productId: "p004", quantity: 1 }], addressId: address.id, paymentMethod: "MOCK_PAYMENT" });
    fx.advance(INVENTORY_CHECK_LATENCY_MS);
    expect((await getOrder(o.code)).status).toBe("PENDING_PAYMENT");
    await open("staff");
    await screen.findByTestId("empty", {}, LONG);
    expect(count("prepare")).toBe("0");
    expect(screen.queryByText(o.code)).not.toBeInTheDocument();
  });

  it("says so when a tab is empty", async () => {
    await open("staff", "dang-giao");
    expect(await screen.findByText("Chưa có đơn nào đang giao", {}, LONG)).toBeInTheDocument();
  });

  it("states the label that the shipping information is simulated", async () => {
    await open("staff");
    expect(screen.getByText("Thông tin vận chuyển mô phỏng — không kết nối đơn vị vận chuyển thật")).toBeInTheDocument();
  });

  it("works for the default seeded Staff and for the Admin over the seeded demo orders, with the actions visible", async () => {
    for (const who of ["staff", "admin"] as const) {
      cleanup();
      fx = await setup({ signedIn: false, seeded: true });
      await open(who);
      await waitFor(() => expect(rows().length).toBeGreaterThan(0), LONG);
      expect(screen.getAllByRole("button", { name: "Bắt đầu chuẩn bị" }).length).toBeGreaterThan(0);
      fireEvent.click(screen.getByRole("link", { name: /Đang chuẩn bị/ }));
      search.current = new URLSearchParams("tab=dang-chuan-bi");
      cleanup();
      render(<FulfilmentPage />);
      expect((await screen.findAllByRole("button", { name: "Xác nhận bàn giao" }, LONG)).length).toBeGreaterThan(0);
    }
  });
});

describe("start preparing", () => {
  it("moves the order to the next tab, records the staff member and shows a toast", async () => {
    await signInAsStaff();
    const o = await place("COD");
    await open("staff");
    await waitFor(() => expect(rows()).toHaveLength(1), LONG);
    fireEvent.click(buttonIn(rowOf(o.code), "Bắt đầu chuẩn bị")!);
    expect(await screen.findByText(`Đã bắt đầu chuẩn bị đơn ${o.code}`, {}, LONG)).toBeInTheDocument();
    await waitFor(() => expect(count("processing")).toBe("1"), LONG);
    expect(count("prepare")).toBe("0");
    expect((await getOrder(o.code)).statusHistory.at(-1)).toMatchObject({ status: "PROCESSING", by: "Phạm Thu Hà" });
  });

  it("explains a stale order instead of acting, and reloads", async () => {
    await signInAsStaff();
    const o = await place("COD");
    await open("staff");
    await waitFor(() => expect(rows()).toHaveLength(1), LONG);
    // Another tab moved the order on while this card still shows "Bắt đầu chuẩn bị".
    const button = buttonIn(rowOf(o.code), "Bắt đầu chuẩn bị")!;
    await advanceOrder(o.code, "PROCESSING");
    fireEvent.click(button);
    const alert = await screen.findByTestId("refusal", {}, LONG);
    expect(alert).toHaveTextContent("Đơn hàng vừa chuyển sang “Đang xử lý”");
    expect((await getOrder(o.code)).statusHistory.filter((h) => h.status === "PROCESSING")).toHaveLength(1);
  });
});

describe("handover form", () => {
  async function processing(method: PaymentMethod = "COD") {
    await signInAsStaff();
    const o = await place(method);
    await advanceOrder(o.code, "PROCESSING");
    await open("staff", "dang-chuan-bi");
    await waitFor(() => expect(rows()).toHaveLength(1), LONG);
    return o;
  }

  it("labels the information as simulated, lists the fictional carriers and Khác, and says stock drops now", async () => {
    const o = await processing();
    fireEvent.click(buttonIn(rowOf(o.code), "Xác nhận bàn giao")!);
    const d = await screen.findByRole("dialog");
    expect(within(d).getByTestId("simulated-notice")).toHaveTextContent("Thông tin vận chuyển mô phỏng — không kết nối đơn vị vận chuyển thật");
    const options = within(within(d).getByLabelText(/^Đơn vị vận chuyển/) as HTMLSelectElement).getAllByRole("option").map((x) => x.textContent);
    expect(options).toEqual(["Chọn đơn vị vận chuyển", "SS Express (mô phỏng)", "Vận chuyển Nhanh (mô phỏng)", "Chuyển phát Sao Mai (mô phỏng)", "Khác"]);
    expect(d).toHaveTextContent(/Tồn kho thực tế giảm ngay/);
    // Nothing is prefilled or generated.
    expect((within(d).getByLabelText(/^Mã vận đơn/) as HTMLInputElement).value).toBe("");
    expect((within(d).getByLabelText(/^Ngày dự kiến giao/) as HTMLInputElement).value).toBe("");
  });

  it("refuses an empty tracking code and no carrier, then accepts the filled form", async () => {
    const o = await processing();
    fireEvent.click(buttonIn(rowOf(o.code), "Xác nhận bàn giao")!);
    await screen.findByRole("dialog");
    fireEvent.click(within(dialog()).getByRole("button", { name: "Xác nhận bàn giao" }));
    expect(await within(dialog()).findByText("Nhập mã vận đơn.")).toBeInTheDocument();
    expect(within(dialog()).getByText("Chọn đơn vị vận chuyển hoặc nhập tên đơn vị khác.")).toBeInTheDocument();
    expect((await getOrder(o.code)).status).toBe("PROCESSING");
    fill(/^Đơn vị vận chuyển/, "SS Express (mô phỏng)");
    fill(/^Mã vận đơn/, "   ");
    fireEvent.click(within(dialog()).getByRole("button", { name: "Xác nhận bàn giao" }));
    expect(await within(dialog()).findByText("Nhập mã vận đơn.")).toBeInTheDocument();
    expect((await getOrder(o.code)).status).toBe("PROCESSING");
  });

  it("refuses an estimated date in the past", async () => {
    const o = await processing();
    await handover(o.code, { date: "2026-12-10" });
    expect(await within(dialog()).findByText("Ngày dự kiến giao không được ở trong quá khứ.")).toBeInTheDocument();
    expect((await getOrder(o.code)).status).toBe("PROCESSING");
  });

  it("Khác needs a typed carrier name and stores it exactly", async () => {
    const o = await processing();
    fireEvent.click(buttonIn(rowOf(o.code), "Xác nhận bàn giao")!);
    await screen.findByRole("dialog");
    fill(/^Đơn vị vận chuyển/, "__other__");
    fill(/^Mã vận đơn/, "TỰ-ĐẶT 7");
    fireEvent.click(within(dialog()).getByRole("button", { name: "Xác nhận bàn giao" }));
    expect(await within(dialog()).findByText("Chọn đơn vị vận chuyển hoặc nhập tên đơn vị khác.")).toBeInTheDocument();
    fireEvent.change(within(dialog()).getByLabelText("Tên đơn vị vận chuyển khác"), { target: { value: "Xe tải nhà Ba" } });
    fireEvent.click(within(dialog()).getByRole("button", { name: "Xác nhận bàn giao" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument(), LONG);
    expect((await getOrder(o.code)).shipping).toMatchObject({ carrier: "Xe tải nhà Ba", trackingCode: "TỰ-ĐẶT 7" });
  });

  it("ships the order: stock falls only now, the SHIPPED movement carries the order code, the card moves to Đang giao with what staff typed", async () => {
    const o = await processing();
    const sku = (await getOrder(o.code)).lines[0].sku;
    const before = (await listInventory({ q: sku })).items.find((r) => r.sku === sku)!.onHand;
    await handover(o.code, { carrier: "Vận chuyển Nhanh (mô phỏng)", tracking: "VCN-4242", date: "2026-12-24", note: "ghi chú nội bộ" });
    expect(await screen.findByText(`Đã bàn giao đơn ${o.code}`, {}, LONG)).toBeInTheDocument();
    const after = (await listInventory({ q: sku })).items.find((r) => r.sku === sku)!.onHand;
    expect(after).toBe(before - 2);
    expect((await listStockMovements({ sku })).find((m) => m.reason === "SHIPPED")).toMatchObject({ orderCode: o.code, delta: -2 });
    await waitFor(() => expect(count("shipping")).toBe("1"), LONG);
    expect(count("processing")).toBe("0");
    cleanup();
    search.current = new URLSearchParams("tab=dang-giao");
    render(<FulfilmentPage />);
    const row = await waitFor(() => {
      const r = rowOf(o.code);
      expect(r).toBeTruthy();
      return r;
    }, LONG);
    const summary = within(row).getByTestId("shipping-summary");
    expect(summary).toHaveTextContent("Vận chuyển Nhanh (mô phỏng)");
    expect(summary).toHaveTextContent("VCN-4242");
    expect(summary).toHaveTextContent("24/12/2026");
    expect(summary).not.toHaveTextContent("ghi chú nội bộ");
    expect((await getOrder(o.code)).statusHistory.at(-1)).toMatchObject({ status: "SHIPPED", by: "Phạm Thu Hà" });
  });

  it("a stale order explains itself in the dialog and does not ship twice", async () => {
    const o = await processing();
    fireEvent.click(buttonIn(rowOf(o.code), "Xác nhận bàn giao")!);
    await screen.findByRole("dialog");
    await advanceOrder(o.code, "SHIPPED", { carrier: "ai đó", trackingCode: "X" });
    fill(/^Đơn vị vận chuyển/, "SS Express (mô phỏng)");
    fill(/^Mã vận đơn/, "SSX-1");
    fireEvent.click(within(dialog()).getByRole("button", { name: "Xác nhận bàn giao" }));
    expect(await within(dialog()).findByRole("alert", {}, LONG)).toHaveTextContent("Đơn hàng vừa chuyển sang “Đang giao hàng”");
    expect(within(dialog()).queryByRole("button", { name: "Xác nhận bàn giao" })).not.toBeInTheDocument();
    expect((await getOrder(o.code)).shipping?.trackingCode).toBe("X");
  });
});

describe("completion", () => {
  async function shipped(method: PaymentMethod) {
    await signInAsStaff();
    const o = await place(method);
    await advanceOrder(o.code, "PROCESSING");
    await advanceOrder(o.code, "SHIPPED", { carrier: "SS Express (mô phỏng)", trackingCode: "SSX-9", estimatedDelivery: "2026-12-20" });
    await open("staff", "dang-giao");
    await waitFor(() => expect(rows()).toHaveLength(1), LONG);
    return o;
  }

  it("COD: needs the ticked collection, then completes and the payment becomes paid", async () => {
    const o = await shipped("COD");
    expect(within(rowOf(o.code)).getByText("Chờ thanh toán")).toBeInTheDocument();
    fireEvent.click(buttonIn(rowOf(o.code), "Giao hàng thành công")!);
    const d = await screen.findByRole("dialog");
    expect(d).toHaveTextContent(/thu .* từ khách/);
    fireEvent.click(within(d).getByRole("button", { name: "Giao hàng thành công" }));
    expect(await within(d).findByText("Xác nhận đã thu tiền COD để hoàn thành đơn.")).toBeInTheDocument();
    expect((await getOrder(o.code)).status).toBe("SHIPPED");
    fireEvent.click(within(d).getByRole("checkbox", { name: /Đã thu tiền COD/ }));
    fireEvent.click(within(d).getByRole("button", { name: "Giao hàng thành công" }));
    expect(await screen.findByText(`Đơn ${o.code} đã giao thành công`, {}, LONG)).toBeInTheDocument();
    const done = await getOrder(o.code);
    expect(done).toMatchObject({ status: "COMPLETED", payment: { status: "SUCCEEDED" } });
    await waitFor(() => expect(count("recent")).toBe("1"), LONG);
    expect(count("shipping")).toBe("0");
  });

  it("Mock Payment: no tick asked, the order just completes and the payment is as it was", async () => {
    const o = await shipped("MOCK_PAYMENT");
    expect(within(rowOf(o.code)).getByText("Thanh toán thành công")).toBeInTheDocument();
    fireEvent.click(buttonIn(rowOf(o.code), "Giao hàng thành công")!);
    const d = await screen.findByRole("dialog");
    expect(within(d).queryByRole("checkbox")).not.toBeInTheDocument();
    fireEvent.click(within(d).getByRole("button", { name: "Giao hàng thành công" }));
    expect(await screen.findByText(`Đơn ${o.code} đã giao thành công`, {}, LONG)).toBeInTheDocument();
    expect(await getOrder(o.code)).toMatchObject({ status: "COMPLETED", payment: { method: "MOCK_PAYMENT", status: "SUCCEEDED" } });
  });

  it("a stale completion is explained and nothing changes", async () => {
    const o = await shipped("COD");
    fireEvent.click(buttonIn(rowOf(o.code), "Giao hàng thành công")!);
    const d = await screen.findByRole("dialog");
    await advanceOrder(o.code, "COMPLETED");
    fireEvent.click(within(d).getByRole("checkbox", { name: /Đã thu tiền COD/ }));
    fireEvent.click(within(d).getByRole("button", { name: "Giao hàng thành công" }));
    expect(await within(d).findByText(/vừa chuyển sang “Đã hoàn thành”/, {}, LONG)).toBeInTheDocument();
    expect((await getOrder(o.code)).payment.status).toBe("PENDING");
  });

  it("edits the shipping information while shipped: prefilled, saved, logged, and the customer sees exactly the new data", async () => {
    const o = await shipped("COD");
    fireEvent.click(buttonIn(rowOf(o.code), "Sửa thông tin vận chuyển")!);
    const d = await screen.findByRole("dialog");
    expect((within(d).getByLabelText(/^Đơn vị vận chuyển/) as HTMLSelectElement).value).toBe("SS Express (mô phỏng)");
    expect((within(d).getByLabelText(/^Mã vận đơn/) as HTMLInputElement).value).toBe("SSX-9");
    expect((within(d).getByLabelText(/^Ngày dự kiến giao/) as HTMLInputElement).value).toBe("2026-12-20");
    fireEvent.click(within(d).getByRole("button", { name: "Lưu thay đổi" })); // nothing changed
    expect(await screen.findByText("Không có thay đổi nào để lưu.", {}, LONG)).toBeInTheDocument();
    expect((await getOrder(o.code)).activity).toBeUndefined();
    fireEvent.click(buttonIn(rowOf(o.code), "Sửa thông tin vận chuyển")!);
    await screen.findByRole("dialog");
    fill(/^Mã vận đơn/, "  SSX-NEW 2 ");
    fireEvent.click(within(dialog()).getByRole("button", { name: "Lưu thay đổi" }));
    expect(await screen.findByText(`Đã cập nhật thông tin vận chuyển đơn ${o.code}`, {}, LONG)).toBeInTheDocument();
    const saved = await getOrder(o.code);
    expect(saved.shipping?.trackingCode).toBe("SSX-NEW 2");
    expect(saved.activity?.[0]).toMatchObject({ kind: "SHIPPING_EDITED", by: "Phạm Thu Hà" });
    await waitFor(() => expect(within(rowOf(o.code)).getByTestId("shipping-summary")).toHaveTextContent("SSX-NEW 2"), LONG);

    cleanup();
    resetRouter(`/don-hang/${o.code}/theo-doi`);
    const { signOut } = await import("@/lib/api/identity");
    void signOut;
    render(<TrackingPage code={o.code} />);
    expect(await screen.findByTestId("tracking-code", {}, LONG)).toHaveTextContent("SSX-NEW 2");
    expect(screen.getByText("SS Express (mô phỏng)")).toBeInTheDocument();
    expect(screen.queryByText(/Phạm Thu Hà/)).not.toBeInTheDocument();
    cleanup();
    render(<OrderPage code={o.code} />);
    expect(await screen.findByText("SSX-NEW 2", {}, LONG)).toBeInTheDocument();
    expect(screen.queryByText(/Phạm Thu Hà/)).not.toBeInTheDocument();
  });
});

describe("permissions", () => {
  it("a staff member without fulfilment.manage gets no data and no buttons from the board", async () => {
    await signInAsStaff();
    await place("COD");
    const db = structuredClone(readDb());
    db.staff.find((s) => s.email === "thuha@shopsphere.vn")!.permissions = ["dashboard.view", "orders.view", "orders.manage"];
    writeDb(db);
    search.current = new URLSearchParams();
    render(<FulfilmentPage />);
    expect(await screen.findByRole("alert", {}, LONG)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Bắt đầu chuẩn bị|Xác nhận bàn giao|Giao hàng thành công/ })).not.toBeInTheDocument();
    expect(screen.queryAllByRole("listitem").filter((li) => li.hasAttribute("data-order"))).toHaveLength(0);
  });

  it("without orders.view the card shows the code but no link to the order page", async () => {
    await signInAsStaff();
    const o = await place("COD");
    const db = structuredClone(readDb());
    db.staff.find((s) => s.email === "thuha@shopsphere.vn")!.permissions = ["fulfilment.manage"];
    writeDb(db);
    search.current = new URLSearchParams();
    render(<FulfilmentPage />);
    await waitFor(() => expect(rows()).toHaveLength(1), LONG);
    expect(within(rowOf(o.code)).queryByRole("link")).not.toBeInTheDocument();
    expect(within(rowOf(o.code)).getByText(o.code)).toBeInTheDocument();
  });
});

describe("wording", () => {
  it("shows no raw status codes and nothing about reviews, returns or complaints on any tab or dialog", async () => {
    await signInAsAdmin();
    const a = await place("COD");
    const b = await place("MOCK_PAYMENT");
    await advanceOrder(b.code, "PROCESSING");
    const c = await place("COD");
    await advanceOrder(c.code, "PROCESSING");
    await advanceOrder(c.code, "SHIPPED", { carrier: "SS Express (mô phỏng)", trackingCode: "T1" });
    void a;
    for (const tab of ["can-chuan-bi", "dang-chuan-bi", "dang-giao", "hoan-thanh"]) {
      cleanup();
      search.current = new URLSearchParams(`tab=${tab}`);
      render(<FulfilmentPage />);
      await screen.findByRole("navigation", { name: "Các bước xử lý giao hàng" }, LONG);
      await waitFor(() => expect(document.body.textContent).not.toMatch(/Đang tải/), LONG);
      const text = document.body.textContent ?? "";
      expect(text).not.toMatch(RAW_CODES);
      expect(text).not.toMatch(FORBIDDEN_FEATURES);
    }
    for (const [tab, name] of [["dang-chuan-bi", "Xác nhận bàn giao"], ["dang-giao", "Giao hàng thành công"], ["dang-giao", "Sửa thông tin vận chuyển"]] as const) {
      cleanup();
      search.current = new URLSearchParams(`tab=${tab}`);
      render(<FulfilmentPage />);
      await waitFor(() => expect(screen.getAllByRole("button", { name }).length).toBeGreaterThan(0), LONG);
      fireEvent.click(screen.getAllByRole("button", { name })[0]);
      const d = await screen.findByRole("dialog");
      expect(d.textContent).not.toMatch(RAW_CODES);
      expect(d.textContent).not.toMatch(FORBIDDEN_FEATURES);
    }
  });
});
