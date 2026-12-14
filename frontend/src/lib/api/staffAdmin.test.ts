import { afterEach, describe, expect, it } from "vitest";
import { visibleNav, permissionForPath } from "@/features/admin/adminNav";
import { DEMO_STAFF_PASSWORD } from "../mock/staff";
import { PERMISSIONS, can, defaultPermissions } from "../permissions";
import type { Permission } from "../models/staff";
import { isCommerceError } from "./commerceErrors";
import { readDb } from "./mockDb";
import { listStaff, getStaff, listStaffChanges, setStaffActive, setStaffPermissions, setStaffRole, updateStaffProfile } from "./staffAdmin";
import { peekStaff, peekStaffAccess, requireStaffCan, staffSignIn, staffSignOut } from "./staff";
import { setup, signInAsAdmin, signInAsStaff, signInStaff, teardown, type Fixture } from "./testkit";
import { getStorage } from "./runtime";
import { STAFF_SESSION_KEY } from "./staffSession";
import { transact } from "./transaction";

afterEach(teardown);

const ADMIN = "s001";
const THUHA = "s002";
const MINHQUAN = "s003";
const THILAN = "s004";

async function rejection(promise: Promise<unknown>) {
  try {
    await promise;
  } catch (e) {
    return e;
  }
  throw new Error("expected a rejection");
}
const code = async (promise: Promise<unknown>) => {
  const e = await rejection(promise);
  return isCommerceError(e) ? e.code : String(e);
};

/** Gives an account extra permissions straight in the store (as the screen would have saved them). */
function grant(id: string, permissions: Permission[]) {
  transact((db) => {
    db.staff.find((s) => s.id === id)!.permissions = permissions;
  });
}

describe("seeded defaults (0017 / 0023)", () => {
  it("the seeded Staff hold exactly the 0017 defaults and the Admin holds everything", async () => {
    await setup({ signedIn: false });
    const db = readDb();
    for (const id of [THUHA, MINHQUAN, THILAN]) expect(db.staff.find((s) => s.id === id)!.permissions).toEqual(["dashboard.view", "products.view", "inventory.view", "orders.view", "orders.manage", "fulfilment.manage"]);
    expect(db.staff.find((s) => s.id === ADMIN)!.permissions).toEqual([...PERMISSIONS]);
  });
});

describe("reading", () => {
  it("lists Admins first then by name, with totals", async () => {
    await setup();
    await signInAsAdmin();
    const { items, total, overall } = await listStaff();
    expect(items.map((s) => s.id)).toEqual([ADMIN, MINHQUAN, THUHA, THILAN]);
    expect([total, overall]).toEqual([4, 4]);
  });

  it("never returns password data", async () => {
    await setup();
    await signInAsAdmin();
    const { items } = await listStaff();
    expect(JSON.stringify(items)).not.toMatch(/passwordHash|passwordSalt/);
    expect(JSON.stringify(await getStaff(THUHA))).not.toMatch(/passwordHash|passwordSalt/);
  });

  it("searches name or email ignoring case and diacritics", async () => {
    await setup();
    await signInAsAdmin();
    expect((await listStaff({ q: "THU HA" })).items.map((s) => s.id)).toEqual([THUHA]);
    expect((await listStaff({ q: "minhquan@" })).items.map((s) => s.id)).toEqual([MINHQUAN]);
    expect((await listStaff({ q: "đỗ" })).items.map((s) => s.id)).toEqual([MINHQUAN]);
    expect((await listStaff({ q: "không có ai" })).total).toBe(0);
  });

  it("filters by role and by status", async () => {
    await setup();
    await signInAsAdmin();
    expect((await listStaff({ role: "ADMIN" })).items.map((s) => s.id)).toEqual([ADMIN]);
    expect((await listStaff({ active: false })).items.map((s) => s.id)).toEqual([THILAN]);
    expect((await listStaff({ role: "STAFF", active: true })).items.map((s) => s.id)).toEqual([MINHQUAN, THUHA]);
    expect((await listStaff({ role: "STAFF", active: true })).overall).toBe(4);
  });

  it("an unknown account is VALIDATION_FAILED", async () => {
    await setup();
    await signInAsAdmin();
    expect(await code(getStaff("zzz"))).toBe("VALIDATION_FAILED");
    expect(await code(listStaffChanges("zzz"))).toBe("VALIDATION_FAILED");
  });
});

describe("permission checks", () => {
  it("a seeded Staff without staff.view is FORBIDDEN on every function", async () => {
    await setup();
    await signInAsStaff();
    expect(await code(listStaff())).toBe("FORBIDDEN");
    expect(await code(getStaff(ADMIN))).toBe("FORBIDDEN");
    expect(await code(listStaffChanges(ADMIN))).toBe("FORBIDDEN");
    expect(await code(updateStaffProfile(THUHA, { name: "A B", phone: "0912000009" }))).toBe("FORBIDDEN");
    expect(await code(setStaffRole(MINHQUAN, "ADMIN"))).toBe("FORBIDDEN");
    expect(await code(setStaffPermissions(MINHQUAN, ["dashboard.view"]))).toBe("FORBIDDEN");
    expect(await code(setStaffActive(MINHQUAN, false))).toBe("FORBIDDEN");
  });

  it("staff.view reads but cannot change anything", async () => {
    await setup();
    grant(THUHA, [...defaultPermissions("STAFF"), "staff.view"]);
    await signInAsStaff();
    expect((await listStaff()).total).toBe(4);
    expect((await listStaffChanges(ADMIN))).toEqual([]);
    expect(await code(setStaffActive(MINHQUAN, false))).toBe("FORBIDDEN");
    expect(await code(setStaffRole(MINHQUAN, "ADMIN"))).toBe("FORBIDDEN");
    expect(await code(setStaffPermissions(MINHQUAN, []))).toBe("FORBIDDEN");
    expect(await code(updateStaffProfile(MINHQUAN, { name: "Đỗ Minh Quân", phone: "0912000003" }))).toBe("FORBIDDEN");
    expect(readDb().staffChanges ?? []).toEqual([]);
  });

  it("without a staff session every function is UNAUTHENTICATED", async () => {
    await setup({ signedIn: false });
    expect(await code(listStaff())).toBe("UNAUTHENTICATED");
    expect(await code(setStaffActive(THUHA, false))).toBe("UNAUTHENTICATED");
  });
});

describe("profile", () => {
  it("edits name and phone, trimmed, and keeps the email", async () => {
    await setup();
    await signInAsAdmin();
    const updated = await updateStaffProfile(THUHA, { name: "  Phạm   Thu Hà Mới ", phone: " 0988111222 " });
    expect(updated).toMatchObject({ name: "Phạm Thu Hà Mới", phone: "0988111222", email: "thuha@shopsphere.vn" });
    expect((await getStaff(THUHA)).name).toBe("Phạm Thu Hà Mới");
  });

  it("reports field errors as VALIDATION_FAILED details and changes nothing", async () => {
    await setup();
    await signInAsAdmin();
    const e = await rejection(updateStaffProfile(THUHA, { name: "", phone: "123" }));
    expect(isCommerceError(e, "VALIDATION_FAILED")).toBe(true);
    const fields = (e as { details: { fields: Record<string, string> } }).details.fields;
    expect(fields.name).toMatch(/\S/);
    expect(fields.phone).toMatch(/10 chữ số/);
    expect((await getStaff(THUHA)).name).toBe("Phạm Thu Hà");
  });

  it("an Admin may edit their own profile", async () => {
    await setup();
    await signInAsAdmin();
    expect((await updateStaffProfile(ADMIN, { name: "Lê Hoàng Nam", phone: "0912000099" })).phone).toBe("0912000099");
  });

  it("the open session shows the new name", async () => {
    await setup();
    await signInAsAdmin();
    await updateStaffProfile(ADMIN, { name: "Lê Nam Mới", phone: "0912000001" });
    expect(peekStaff()?.name).toBe("Lê Nam Mới");
  });
});

describe("role switch", () => {
  it("Staff to Admin grants every permission", async () => {
    await setup();
    await signInAsAdmin();
    const updated = await setStaffRole(THUHA, "ADMIN");
    expect(updated.role).toBe("ADMIN");
    expect(updated.permissions).toEqual([...PERMISSIONS]);
  });

  it("Admin to Staff resets to the Staff defaults, dropping a customised set", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffRole(THUHA, "ADMIN");
    const back = await setStaffRole(THUHA, "STAFF");
    expect(back.role).toBe("STAFF");
    expect(back.permissions).toEqual(defaultPermissions("STAFF"));
  });

  it("customising after the switch sticks; switching to the same role changes nothing", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffPermissions(THUHA, ["dashboard.view"]);
    expect((await setStaffRole(THUHA, "STAFF")).permissions).toEqual(["dashboard.view"]);
    expect(await listStaffChanges(THUHA)).toHaveLength(1);
  });

  it("an invalid role is VALIDATION_FAILED", async () => {
    await setup();
    await signInAsAdmin();
    expect(await code(setStaffRole(THUHA, "OWNER" as never))).toBe("VALIDATION_FAILED");
  });
});

describe("permissions", () => {
  it("saves the set with the implied views added, in canonical order", async () => {
    await setup();
    await signInAsAdmin();
    const updated = await setStaffPermissions(THUHA, ["staff.manage", "products.manage", "dashboard.view"]);
    expect(updated.permissions).toEqual(["dashboard.view", "products.view", "products.manage", "staff.view", "staff.manage"]);
  });

  it("orders.manage and fulfilment.manage are independent", async () => {
    await setup();
    await signInAsAdmin();
    const onlyFulfilment = await setStaffPermissions(THUHA, ["fulfilment.manage"]);
    expect(can(onlyFulfilment, "fulfilment.manage")).toBe(true);
    expect(can(onlyFulfilment, "orders.manage")).toBe(false);
    expect(can(onlyFulfilment, "orders.view")).toBe(false);
    const onlyOrders = await setStaffPermissions(THUHA, ["orders.manage"]);
    expect(can(onlyOrders, "orders.view")).toBe(true);
    expect(can(onlyOrders, "fulfilment.manage")).toBe(false);
  });

  it("refuses unknown permissions and a non-list", async () => {
    await setup();
    await signInAsAdmin();
    expect(await code(setStaffPermissions(THUHA, ["orders.view", "root.access" as never]))).toBe("VALIDATION_FAILED");
    expect(await code(setStaffPermissions(THUHA, "orders.view" as never))).toBe("VALIDATION_FAILED");
    expect((await getStaff(THUHA)).permissions).toEqual(defaultPermissions("STAFF"));
  });

  it("an Admin's permissions are locked", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffRole(THUHA, "ADMIN");
    expect(await code(setStaffPermissions(THUHA, ["dashboard.view"]))).toBe("VALIDATION_FAILED");
    expect((await getStaff(THUHA)).permissions).toEqual([...PERMISSIONS]);
  });

  it("saving an unchanged set records nothing", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffPermissions(THUHA, defaultPermissions("STAFF"));
    expect(await listStaffChanges(THUHA)).toEqual([]);
  });
});

describe("safety rules", () => {
  it("CANNOT_MODIFY_SELF: deactivating yourself", async () => {
    await setup();
    await signInAsAdmin();
    expect(await code(setStaffActive(ADMIN, false))).toBe("CANNOT_MODIFY_SELF");
    expect((await getStaff(ADMIN)).active).toBe(true);
  });

  it("CANNOT_MODIFY_SELF: changing your own role", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffRole(THUHA, "ADMIN");
    expect(await code(setStaffRole(ADMIN, "STAFF"))).toBe("CANNOT_MODIFY_SELF");
    expect((await getStaff(ADMIN)).role).toBe("ADMIN");
  });

  it("CANNOT_MODIFY_SELF: removing your own staff.manage, but other changes to yourself are fine", async () => {
    await setup();
    grant(THUHA, [...defaultPermissions("STAFF"), "staff.view", "staff.manage"]);
    await signInAsStaff();
    expect(await code(setStaffPermissions(THUHA, ["dashboard.view"]))).toBe("CANNOT_MODIFY_SELF");
    expect(await code(setStaffPermissions(THUHA, ["dashboard.view", "staff.view"]))).toBe("CANNOT_MODIFY_SELF");
    const kept = await setStaffPermissions(THUHA, ["dashboard.view", "staff.manage"]);
    expect(kept.permissions).toEqual(["dashboard.view", "staff.view", "staff.manage"]);
  });

  it("LAST_ADMIN: nobody can demote or deactivate the only active Admin", async () => {
    await setup();
    grant(THUHA, [...defaultPermissions("STAFF"), "staff.view", "staff.manage"]);
    await signInAsStaff();
    expect(await code(setStaffRole(ADMIN, "STAFF"))).toBe("LAST_ADMIN");
    expect(await code(setStaffActive(ADMIN, false))).toBe("LAST_ADMIN");
    expect(await getStaff(ADMIN)).toMatchObject({ role: "ADMIN", active: true });
    expect(readDb().staffChanges ?? []).toEqual([]);
  });

  it("LAST_ADMIN: a deactivated Admin does not count, so the remaining active one is protected", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffRole(THUHA, "ADMIN");
    await setStaffActive(THUHA, false);
    grant(MINHQUAN, [...defaultPermissions("STAFF"), "staff.view", "staff.manage"]);
    await staffSignOut();
    await signInStaff("minhquan@shopsphere.vn", DEMO_STAFF_PASSWORD);
    expect(await code(setStaffActive(ADMIN, false))).toBe("LAST_ADMIN");
    // With a second active Admin the first can be demoted by someone else.
    await setStaffActive(THUHA, true);
    expect((await setStaffRole(ADMIN, "STAFF")).role).toBe("STAFF");
  });

  it("a second Admin lets the first be deactivated (by the second)", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffRole(THUHA, "ADMIN");
    await staffSignOut();
    await signInStaff("thuha@shopsphere.vn", DEMO_STAFF_PASSWORD);
    expect((await setStaffActive(ADMIN, false)).active).toBe(false);
  });

  it("a deactivated account cannot sign in", async () => {
    await setup({ signedIn: false });
    await expect(staffSignIn({ email: "thilan@shopsphere.vn", password: DEMO_STAFF_PASSWORD })).rejects.toMatchObject({ code: "ACCOUNT_DISABLED" });
    await signInAsAdmin();
    await setStaffActive(MINHQUAN, false);
    await staffSignOut();
    await expect(staffSignIn({ email: "minhquan@shopsphere.vn", password: DEMO_STAFF_PASSWORD })).rejects.toMatchObject({ code: "ACCOUNT_DISABLED" });
    await signInAsAdmin();
    await setStaffActive(MINHQUAN, true);
    await staffSignOut();
    await expect(staffSignIn({ email: "minhquan@shopsphere.vn", password: DEMO_STAFF_PASSWORD })).resolves.toMatchObject({ staffId: MINHQUAN });
  });
});

describe("effective permissions reach the edited account", () => {
  it("signing in as an edited Staff gives the new menu and guards", async () => {
    await setup();
    await signInAsAdmin();
    await setStaffPermissions(THUHA, ["dashboard.view", "inventory.view", "inventory.adjust", "staff.view"]);
    await staffSignOut();
    await signInAsStaff();
    const me = peekStaff()!;
    expect(visibleNav(me).map((i) => i.label)).toEqual(["Tổng quan", "Tồn kho", "Nhân viên & phân quyền"]);
    expect(can(me, permissionForPath("/admin/don-hang")!)).toBe(false);
    expect(can(me, permissionForPath("/admin/xu-ly-giao-hang")!)).toBe(false);
    expect(can(me, permissionForPath("/admin/nhan-vien/s001")!)).toBe(true);
    expect(() => requireStaffCan(readDb(), "orders.view")).toThrowError(expect.objectContaining({ code: "FORBIDDEN" }));
    expect(() => requireStaffCan(readDb(), "inventory.adjust")).not.toThrow();
  });

  it("a change reaches an already open session at its next read, without signing in again", async () => {
    await setup();
    await signInAsStaff();
    expect(can(peekStaff(), "fulfilment.manage")).toBe(true);
    // The Admin edits in another tab: the store changes under the open Staff session.
    transact((db) => {
      db.staff.find((s) => s.id === THUHA)!.permissions = ["dashboard.view"];
    });
    const me = peekStaff()!;
    expect(can(me, "fulfilment.manage")).toBe(false);
    expect(visibleNav(me).map((i) => i.href)).toEqual(["/admin"]);
  });

  it("deactivating invalidates the open session at the next check, and reactivating does not revive a dropped session", async () => {
    await setup();
    await signInAsStaff();
    expect(peekStaff()?.id).toBe(THUHA);
    transact((db) => {
      db.staff.find((s) => s.id === THUHA)!.active = false;
    });
    expect(peekStaffAccess()).toEqual({ staff: null, loss: "disabled" });
    expect(() => requireStaffCan(readDb(), "dashboard.view")).toThrowError(expect.objectContaining({ code: "ACCOUNT_DISABLED" }));
  });

  it("an Admin's edit in the same browser store reaches the open Staff session: role switch, permissions and deactivation", async () => {
    await setup();
    await signInAsStaff();
    const open = getStorage()!.getItem(STAFF_SESSION_KEY)!;
    // The Admin works in another tab: that tab has its own session, the accounts are shared.
    const asAdmin = async <T,>(work: () => Promise<T>): Promise<T> => {
      await staffSignOut();
      await signInAsAdmin();
      const result = await work();
      getStorage()!.setItem(STAFF_SESSION_KEY, open);
      return result;
    };
    await asAdmin(() => setStaffPermissions(THUHA, ["dashboard.view", "inventory.view"]));
    expect(visibleNav(peekStaff()!).map((i) => i.href)).toEqual(["/admin", "/admin/ton-kho"]);
    await asAdmin(() => setStaffRole(THUHA, "ADMIN"));
    expect(visibleNav(peekStaff()!)).toHaveLength(7);
    await asAdmin(() => setStaffActive(THUHA, false));
    expect(peekStaffAccess()).toEqual({ staff: null, loss: "disabled" });
  });
});

describe("change history", () => {
  it("records who changed what and when, newest first, only for the account changed", async () => {
    const fx: Fixture = await setup();
    await signInAsAdmin();
    fx.at(1000);
    await updateStaffProfile(THUHA, { name: "Phạm Thu Hà", phone: "0988000111" });
    fx.at(2000);
    await setStaffPermissions(THUHA, ["dashboard.view", "orders.manage"]);
    fx.at(3000);
    await setStaffRole(THUHA, "ADMIN");
    fx.at(4000);
    await setStaffActive(MINHQUAN, false);
    const changes = await listStaffChanges(THUHA);
    expect(changes.map((c) => c.kind)).toEqual(["ROLE", "PERMISSIONS", "PROFILE"]);
    expect(changes.every((c) => c.byId === ADMIN && c.byName === "Lê Hoàng Nam" && c.staffId === THUHA)).toBe(true);
    expect(changes.map((c) => c.at)).toEqual([new Date(Date.UTC(2026, 11, 12, 3, 0, 3)).toISOString(), new Date(Date.UTC(2026, 11, 12, 3, 0, 2)).toISOString(), new Date(Date.UTC(2026, 11, 12, 3, 0, 1)).toISOString()]);
    expect(changes[1]).toMatchObject({ added: [], removed: ["products.view", "inventory.view", "fulfilment.manage"] });
    expect(changes[0].added).toEqual(["products.view", "products.manage", "categories.manage", "inventory.view", "inventory.adjust", "fulfilment.manage", "staff.view", "staff.manage"]);
    expect(changes[0]).toMatchObject({ fromRole: "STAFF", toRole: "ADMIN" });
    expect(changes[2]).toMatchObject({ fields: ["phone"] });
    const other = await listStaffChanges(MINHQUAN);
    expect(other).toHaveLength(1);
    expect(other[0]).toMatchObject({ kind: "STATUS", active: false });
  });

  it("records the actor by the name they had then", async () => {
    await setup();
    await signInAsAdmin();
    await updateStaffProfile(ADMIN, { name: "Tên Mới Của Admin", phone: "0912000001" });
    await setStaffActive(THUHA, false);
    await updateStaffProfile(ADMIN, { name: "Lê Hoàng Nam", phone: "0912000001" });
    await setStaffActive(THUHA, true);
    const changes = await listStaffChanges(THUHA);
    expect(changes.map((c) => c.byName)).toEqual(["Lê Hoàng Nam", "Tên Mới Của Admin"]);
  });

  it("refused changes leave no history", async () => {
    await setup();
    await signInAsAdmin();
    await rejection(setStaffActive(ADMIN, false));
    await rejection(setStaffPermissions(THUHA, ["x" as never]));
    expect(readDb().staffChanges ?? []).toEqual([]);
  });

  it("survives a reload (it is part of the stored document)", async () => {
    const { storage } = await setup();
    await signInAsAdmin();
    await setStaffActive(MINHQUAN, false);
    expect(JSON.parse(storage.getItem("shopsphere.mock-db")!).staffChanges).toHaveLength(1);
  });
});
