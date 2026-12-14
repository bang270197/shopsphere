import { afterEach, describe, expect, it } from "vitest";
import { DEMO_PASSWORD, DEMO_USER } from "../mock/users";
import { DEMO_ADMIN_PASSWORD, DEMO_STAFF_PASSWORD } from "../mock/staff";
import { PERMISSIONS } from "../permissions";
import { getProfile, getSession, signIn, signOut } from "./identity";
import { DB_STORAGE_KEY, readDb } from "./mockDb";
import { listOrders } from "./orders";
import { getDashboardStats, getStaffSession, peekStaff, peekStaffAccess, requireStaffCan, staffSignIn, staffSignOut } from "./staff";
import { STAFF_SESSION_KEY, STAFF_SESSION_TTL_MS } from "./staffSession";
import { setup, signInAsAdmin, signInAsStaff, teardown } from "./testkit";
import { transact } from "./transaction";

afterEach(teardown);

const HOUR = 3_600_000;

function patchStaff(id: string, change: (s: ReturnType<typeof readDb>["staff"][number]) => void) {
  transact((db) => change(db.staff.find((s) => s.id === id)!));
}

describe("seeded staff", () => {
  it("has one Admin and three Staff, one of them deactivated, with the right default permissions", async () => {
    await setup({ signedIn: false });
    const staff = readDb().staff;
    expect(staff.map((s) => s.role)).toEqual(["ADMIN", "STAFF", "STAFF", "STAFF"]);
    expect(staff.filter((s) => !s.active)).toHaveLength(1);
    expect(staff[0].permissions).toEqual([...PERMISSIONS]);
    expect(staff[1].permissions).toEqual(["dashboard.view", "products.view", "inventory.view", "orders.view", "orders.manage", "fulfilment.manage"]);
  });

  it("stores only a salted digest, never a password, and keeps staff apart from customers", async () => {
    const { storage } = await setup({ signedIn: false });
    await signInAsAdmin();
    const raw = `${storage.getItem(DB_STORAGE_KEY)}${storage.getItem(STAFF_SESSION_KEY)}`;
    for (const password of [DEMO_ADMIN_PASSWORD, DEMO_STAFF_PASSWORD, DEMO_PASSWORD]) expect(raw).not.toContain(password);
    for (const s of readDb().staff) {
      expect(s.passwordSalt).toMatch(/^[0-9a-f]{32}$/);
      expect(s.passwordHash).toMatch(/^[0-9a-f]{64}$/);
    }
    expect(readDb().users.some((u) => readDb().staff.some((s) => s.email === u.email))).toBe(false);
  });

  it("adds the seeded staff to a stored database saved before staff existed", async () => {
    const { storage } = await setup({ signedIn: false });
    const stored = JSON.parse(storage.getItem(DB_STORAGE_KEY) ?? "null") ?? JSON.parse(JSON.stringify(readDb()));
    delete stored.staff;
    storage.setItem(DB_STORAGE_KEY, JSON.stringify(stored));
    expect(readDb().staff).toHaveLength(4);
  });
});

describe("staff sign-in", () => {
  it("signs the Admin in with email and password, in its own storage key, for eight hours", async () => {
    const { storage } = await setup({ signedIn: false });
    const session = await staffSignIn({ email: " Admin@ShopSphere.vn ", password: DEMO_ADMIN_PASSWORD });
    expect(session).toMatchObject({ staffId: "s001", role: "ADMIN" });
    expect(session.expiresAt - Date.UTC(2026, 11, 12, 3, 0, 0)).toBe(STAFF_SESSION_TTL_MS);
    expect(STAFF_SESSION_TTL_MS).toBe(8 * HOUR);
    expect(JSON.parse(storage.getItem(STAFF_SESSION_KEY)!)).toMatchObject({ staffId: "s001" });
    expect((await getStaffSession())?.name).toBe("Lê Hoàng Nam");
    expect(readDb().staff[0].lastLoginAt).toBe("2026-12-12T03:00:00.000Z");
  });

  it("rejects wrong credentials alike for a bad password and an unknown email", async () => {
    await setup({ signedIn: false });
    const wrong = await staffSignIn({ email: "admin@shopsphere.vn", password: "sai" }).catch((e) => e);
    const unknown = await staffSignIn({ email: "ai-do@shopsphere.vn", password: DEMO_ADMIN_PASSWORD }).catch((e) => e);
    expect(wrong).toMatchObject({ code: "INVALID_CREDENTIALS", status: 401 });
    expect(unknown.message).toBe(wrong.message);
    expect(await getStaffSession()).toBeNull();
  });

  it("refuses a deactivated account with the stated message and opens no session", async () => {
    const { storage } = await setup({ signedIn: false });
    await expect(staffSignIn({ email: "thilan@shopsphere.vn", password: DEMO_STAFF_PASSWORD })).rejects.toMatchObject({ code: "ACCOUNT_DISABLED", message: "Tài khoản đã bị vô hiệu hóa" });
    expect(storage.getItem(STAFF_SESSION_KEY)).toBeNull();
    expect(peekStaff()).toBeNull();
  });

  it("does not reveal that an account is deactivated to someone with the wrong password", async () => {
    await setup({ signedIn: false });
    await expect(staffSignIn({ email: "thilan@shopsphere.vn", password: "sai" })).rejects.toMatchObject({ code: "INVALID_CREDENTIALS" });
  });

  it("signs out without touching the customer session", async () => {
    await setup();
    await signInAsAdmin();
    await staffSignOut();
    expect(peekStaff()).toBeNull();
    expect((await getSession())?.userId).toBe(DEMO_USER.id);
  });
});

describe("session validity", () => {
  it("expires exactly at eight hours", async () => {
    const fx = await setup({ signedIn: false });
    await signInAsStaff();
    fx.at(8 * HOUR - 1);
    expect(peekStaff()?.id).toBe("s002");
    fx.at(8 * HOUR);
    expect(peekStaffAccess()).toEqual({ staff: null, loss: "expired" });
    await expect(getDashboardStats()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });

  it("re-validates against the account: deactivation ends an open session at once", async () => {
    await setup({ signedIn: false });
    await signInAsStaff();
    expect(peekStaff()).not.toBeNull();
    patchStaff("s002", (s) => (s.active = false));
    expect(peekStaffAccess()).toEqual({ staff: null, loss: "disabled" });
    await expect(getDashboardStats()).rejects.toMatchObject({ code: "ACCOUNT_DISABLED" });
  });

  it("re-validates permissions too: a removed permission is gone on the next read, a granted one appears", async () => {
    await setup({ signedIn: false });
    await signInAsStaff();
    await expect(getDashboardStats()).resolves.toBeDefined();
    patchStaff("s002", (s) => (s.permissions = s.permissions.filter((p) => p !== "dashboard.view")));
    await expect(getDashboardStats()).rejects.toMatchObject({ code: "FORBIDDEN" });
    patchStaff("s002", (s) => s.permissions.push("dashboard.view"));
    await expect(getDashboardStats()).resolves.toBeDefined();
  });

  it("drops a session whose account no longer exists", async () => {
    await setup({ signedIn: false });
    await signInAsStaff();
    transact((db) => void (db.staff = db.staff.filter((s) => s.id !== "s002")));
    expect(peekStaff()).toBeNull();
  });
});

describe("customer and staff sessions never mix", () => {
  it("a customer session grants no admin access", async () => {
    await setup(); // signed in as the demo customer
    expect(peekStaff()).toBeNull();
    await expect(getDashboardStats()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
    expect(() => requireStaffCan(readDb(), "orders.view")).toThrowError(expect.objectContaining({ code: "UNAUTHENTICATED" }));
  });

  it("a staff session does not act as a customer", async () => {
    await setup({ signedIn: false });
    await signInAsAdmin();
    expect(await getSession()).toBeNull();
    await expect(getProfile()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
    await expect(listOrders()).rejects.toMatchObject({ code: "UNAUTHENTICATED" });
  });

  it("both can be signed in at once and each ends on its own", async () => {
    await setup({ signedIn: false });
    await signIn({ identifier: DEMO_USER.email, password: DEMO_PASSWORD });
    await signInAsAdmin();
    expect((await getSession())?.userId).toBe(DEMO_USER.id);
    expect(peekStaff()?.id).toBe("s001");
    await signOut();
    expect(peekStaff()?.id).toBe("s001");
    expect(await getSession()).toBeNull();
  });
});

describe("adapter permission checks", () => {
  it("throws a typed FORBIDDEN (403) with the permission when the account lacks it", async () => {
    await setup({ signedIn: false });
    await signInAsStaff();
    const error = (() => {
      try {
        requireStaffCan(readDb(), "staff.manage");
      } catch (e) {
        return e;
      }
    })();
    expect(error).toMatchObject({ code: "FORBIDDEN", status: 403, details: { permission: "staff.manage" } });
  });

  it("lets the Admin through every permission and the Staff through its defaults only", async () => {
    await setup({ signedIn: false });
    await signInAsAdmin();
    for (const p of PERMISSIONS) expect(requireStaffCan(readDb(), p).id).toBe("s001");
    await staffSignOut();
    await signInAsStaff();
    expect(requireStaffCan(readDb(), "orders.manage").id).toBe("s002");
    for (const p of ["staff.view", "staff.manage", "products.manage", "categories.manage", "inventory.adjust"] as const) {
      expect(() => requireStaffCan(readDb(), p)).toThrowError(expect.objectContaining({ code: "FORBIDDEN" }));
    }
  });
});

describe("getDashboardStats", () => {
  it("counts every order in the database, not only one customer's", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsStaff();
    const before = (await getDashboardStats()).totalOrders;
    expect(before).toBe(readDb().orders.length);
    expect(before).toBeGreaterThanOrEqual(15);
    transact((db) => {
      const copy = structuredClone(db.orders[0]);
      copy.code = "SS202612120999";
      copy.userId = "u999"; // somebody else's order
      db.orders.push(copy);
    });
    expect((await getDashboardStats()).totalOrders).toBe(before + 1);
  });

  it("reports the seeded history's definitions: awaiting = CONFIRMED, in delivery = SHIPPED", async () => {
    await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    const stats = await getDashboardStats();
    const orders = readDb().orders;
    expect(stats.awaitingProcessing).toBe(orders.filter((o) => o.status === "CONFIRMED").length);
    expect(stats.inDelivery).toBe(orders.filter((o) => o.status === "SHIPPED").length);
    expect(stats.totalProducts).toBe(40);
    expect(stats.byStatus.reduce((s, r) => s + r.count, 0)).toBe(stats.totalOrders);
    expect(stats.perDay).toHaveLength(14);
  });

  it("applies due expiries first, so a lapsed hold counts as expired", async () => {
    const fx = await setup({ signedIn: false, seeded: true });
    await signInAsAdmin();
    const pending = readDb().orders.filter((o) => o.status === "PENDING_PAYMENT").length;
    expect(pending).toBeGreaterThan(0);
    fx.advance(HOUR); // seeded hold was placed minutes ago; 15 minutes lapse
    const stats = await getDashboardStats();
    expect(stats.byStatus.find((r) => r.status === "PENDING_PAYMENT")).toBeUndefined();
  });
});
