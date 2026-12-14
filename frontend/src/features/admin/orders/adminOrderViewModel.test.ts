import { describe, expect, it } from "vitest";
import type { Order } from "@/lib/models/order";
import { attemptRows, collectionNote, historyEntries, itemsSummary, refundedAmount, shippingRows, unitCount } from "./adminOrderViewModel";

const line = (name: string, quantity = 1) => ({ name, quantity }) as Order["lines"][number];
const base = (patch: Partial<Order> = {}): Order =>
  ({
    code: "SS202612120001",
    status: "CONFIRMED",
    placedAt: "2026-12-12T03:00:00.000Z",
    updatedAt: "2026-12-12T03:00:02.000Z",
    statusHistory: [],
    lines: [line("Tai nghe Aurora")],
    refunds: [],
    payment: { method: "COD", status: "PENDING", amount: 100000, attempts: [] },
    ...patch,
  }) as Order;

describe("items summary", () => {
  it("names the first product and counts the other lines", () => {
    expect(itemsSummary(base({ lines: [line("Tai nghe Aurora")] }))).toBe("Tai nghe Aurora");
    expect(itemsSummary(base({ lines: [line("Tai nghe Aurora"), line("Loa"), line("Sạc")] }))).toBe("Tai nghe Aurora và 2 sản phẩm khác");
  });
  it("counts units, not lines", () => {
    expect(unitCount(base({ lines: [line("A", 2), line("B", 3)] }))).toBe(5);
  });
});

describe("status history with actors", () => {
  it("uses the recorded actor, kind by actor", () => {
    const entries = historyEntries(
      base({
        statusHistory: [
          { status: "PENDING_INVENTORY", at: "2026-12-12T03:00:00.000Z", by: "Khách hàng" },
          { status: "CONFIRMED", at: "2026-12-12T03:00:02.000Z", by: "Hệ thống" },
          { status: "PROCESSING", at: "2026-12-12T04:00:00.000Z", by: "Phạm Thu Hà" },
        ],
      }),
    );
    expect(entries.map((e) => [e.label, e.actor, e.actorKind])).toEqual([
      ["Đang kiểm tra tồn kho", "Khách hàng", "customer"],
      ["Đã xác nhận", "Hệ thống", "system"],
      ["Đang xử lý", "Phạm Thu Hà", "staff"],
    ]);
  });

  it("derives the actor for history written before actors were kept", () => {
    const at = "2026-12-12T03:00:00.000Z";
    const statuses = ["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED"] as const;
    const entries = historyEntries(base({ statusHistory: statuses.map((status) => ({ status, at })) }));
    expect(entries.map((e) => e.actor)).toEqual(["Khách hàng", "Hệ thống", "Hệ thống", "Nhân viên cửa hàng", "Nhân viên cửa hàng", "Nhân viên cửa hàng"]);
    const byCustomer = historyEntries(base({ status: "CANCELLED", cancelledBy: "customer", statusHistory: [{ status: "CANCELLED", at }] }));
    const byStaff = historyEntries(base({ status: "CANCELLED", cancelledBy: "staff", statusHistory: [{ status: "CANCELLED", at }] }));
    expect(byCustomer[0].actor).toBe("Khách hàng");
    expect(byStaff[0].actor).toBe("Nhân viên cửa hàng");
  });

  it("attaches the cancel reason to the cancelled entry only", () => {
    const at = "2026-12-12T03:00:00.000Z";
    const entries = historyEntries(base({ status: "CANCELLED", cancelReason: "Hết hàng thực tế", statusHistory: [{ status: "CONFIRMED", at }, { status: "CANCELLED", at, by: "Lê Hoàng Nam" }] }));
    expect(entries[0].detail).toBeUndefined();
    expect(entries[1].detail).toBe("Lý do hủy: Hết hàng thực tế");
  });

  it("never exposes a raw status code as a label", () => {
    const at = "2026-12-12T03:00:00.000Z";
    const all = (["PENDING_INVENTORY", "PENDING_PAYMENT", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED", "EXPIRED", "REJECTED_OUT_OF_STOCK"] as const).map((status) => ({ status, at }));
    for (const entry of historyEntries(base({ statusHistory: all }))) expect(entry.label).not.toMatch(/[A-Z]_[A-Z]|^[A-Z]+$/);
  });
});

describe("payment tracking lines", () => {
  it("COD waiting for cash says so; once collected nothing is said; a completed COD never recorded is flagged", () => {
    expect(collectionNote(base({ status: "CONFIRMED" }))).toBe("Chờ thu tiền khi giao hàng");
    expect(collectionNote(base({ status: "SHIPPED" }))).toBe("Chờ thu tiền khi giao hàng");
    expect(collectionNote(base({ status: "COMPLETED" }))).toBe("Chưa ghi nhận khoản thu tiền COD.");
    expect(collectionNote(base({ status: "COMPLETED", payment: { method: "COD", status: "SUCCEEDED", amount: 1, attempts: [] } }))).toBeUndefined();
    expect(collectionNote(base({ status: "CANCELLED" }))).toBeUndefined();
  });

  it("a Mock order awaiting payment shows how long the hold lasts", () => {
    const note = collectionNote(base({ status: "PENDING_PAYMENT", expiresAt: "2026-12-12T03:15:00.000Z", payment: { method: "MOCK_PAYMENT", status: "PENDING", amount: 1, attempts: [] } }));
    expect(note).toMatch(/^Giữ hàng chờ thanh toán đến 12\/12\/2026 10:15\.$/);
  });

  it("attempts and refunds read as words and sums", () => {
    const order = base({
      payment: { method: "MOCK_PAYMENT", status: "REFUNDED", amount: 300, attempts: [{ at: "a", result: "FAILED" }, { at: "b", result: "SUCCEEDED" }, { at: "c", result: "LATE_IGNORED" }] },
      refunds: [{ at: "x", amount: 100, reason: "Hủy đơn hàng" }, { at: "y", amount: 200, reason: "Hoàn tiền" }],
    });
    expect(attemptRows(order).map((a) => a.label)).toEqual(["Không thành công", "Thành công", "Đến muộn, không được ghi nhận"]);
    expect(refundedAmount(order)).toBe(300);
  });

  it("shipping rows show only what staff entered", () => {
    expect(shippingRows(base({ shipping: { method: "Giao hàng tiêu chuẩn" } }))).toEqual([]);
    expect(shippingRows(base({ shipping: { method: "x", carrier: "GHN", trackingCode: "ABC1", estimatedDelivery: "2026-12-20" } }))).toEqual([
      { label: "Đơn vị vận chuyển", value: "GHN" },
      { label: "Mã vận đơn", value: "ABC1" },
      { label: "Dự kiến giao", value: "20/12/2026" },
    ]);
  });

  it("shows the internal note in the admin rows (the customer screens never read it)", () => {
    expect(shippingRows(base({ shipping: { method: "x", carrier: "A", trackingCode: "B", note: "gọi trước" } })).at(-1)).toEqual({ label: "Ghi chú nội bộ", value: "gọi trước" });
  });
});

describe("staff actions in the history (0022)", () => {
  const at = "2026-12-12T04:00:00.000Z";
  it("lists a shipping edit and a COD collection with their actor, merged by time, status entries first at the same instant", () => {
    const entries = historyEntries(
      base({
        status: "COMPLETED",
        statusHistory: [{ status: "SHIPPED", at: "2026-12-12T03:30:00.000Z", by: "Phạm Thu Hà" }, { status: "COMPLETED", at, by: "Phạm Thu Hà" }],
        activity: [
          { kind: "COD_COLLECTED", at, by: "Phạm Thu Hà" },
          { kind: "SHIPPING_EDITED", at: "2026-12-12T03:45:00.000Z", by: "Lê Hoàng Nam", detail: "Mã vận đơn: A → B" },
        ],
      }),
    );
    expect(entries.map((e) => e.label)).toEqual(["Đang giao hàng", "Sửa thông tin vận chuyển", "Đã hoàn thành", "Ghi nhận thu tiền COD"]);
    expect(entries[1]).toMatchObject({ actor: "Lê Hoàng Nam", actorKind: "staff", detail: "Mã vận đơn: A → B" });
    expect(entries[1].status).toBeUndefined();
    expect(entries.map((e) => e.label).join(" ")).not.toMatch(/[A-Z]_[A-Z]/);
  });

  it("an order without activity reads exactly as before", () => {
    expect(historyEntries(base({ statusHistory: [{ status: "CONFIRMED", at }] }))).toHaveLength(1);
  });
});
