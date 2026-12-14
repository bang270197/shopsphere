import { describe, expect, it } from "vitest";
import type { Permission, Staff } from "./models/staff";
import { IMPLIED_PERMISSIONS, PERMISSIONS, can, canAny, defaultPermissions, dependentsIn, diffPermissions, samePermissions, setPermission, withImplied } from "./permissions";

const account = (permissions: Permission[], active = true): Pick<Staff, "active" | "permissions"> => ({ active, permissions });

const STAFF_ALLOWED: Permission[] = ["dashboard.view", "products.view", "inventory.view", "orders.view", "orders.manage", "fulfilment.manage"];

describe("permission list", () => {
  it("has the eleven permissions of the model", () => {
    expect(PERMISSIONS).toHaveLength(11);
    expect(new Set(PERMISSIONS).size).toBe(11);
  });
});

describe("can(): role default truth table", () => {
  it.each(PERMISSIONS)("Admin may %s", (permission) => {
    expect(can(account(defaultPermissions("ADMIN")), permission)).toBe(true);
  });

  it.each(PERMISSIONS)("Staff default for %s", (permission) => {
    expect(can(account(defaultPermissions("STAFF")), permission)).toBe(STAFF_ALLOWED.includes(permission));
  });

  it("Staff defaults are exactly the six owner-approved permissions", () => {
    expect(defaultPermissions("STAFF").sort()).toEqual([...STAFF_ALLOWED].sort());
    expect(defaultPermissions("ADMIN")).toEqual([...PERMISSIONS]);
  });
});

describe("can(): edge cases", () => {
  it("nobody may do anything", () => {
    for (const p of PERMISSIONS) {
      expect(can(null, p)).toBe(false);
      expect(can(undefined, p)).toBe(false);
    }
  });

  it("a deactivated account may do nothing, whatever it holds", () => {
    for (const p of PERMISSIONS) expect(can(account(defaultPermissions("ADMIN"), false), p)).toBe(false);
  });

  it("an empty set may do nothing", () => {
    for (const p of PERMISSIONS) expect(can(account([]), p)).toBe(false);
  });

  it("a manage permission implies its view, and nothing else", () => {
    expect(can(account(["orders.manage"]), "orders.view")).toBe(true);
    expect(can(account(["products.manage"]), "products.view")).toBe(true);
    expect(can(account(["inventory.adjust"]), "inventory.view")).toBe(true);
    expect(can(account(["staff.manage"]), "staff.view")).toBe(true);
    expect(can(account(["orders.view"]), "orders.manage")).toBe(false);
    expect(can(account(["categories.manage"]), "products.view")).toBe(false);
    expect(can(account(["fulfilment.manage"]), "orders.view")).toBe(false);
  });

  it("canAny needs one of the listed permissions", () => {
    expect(canAny(account(["orders.view"]), ["staff.view", "orders.view"])).toBe(true);
    expect(canAny(account(["orders.view"]), ["staff.view"])).toBe(false);
    expect(canAny(account(["orders.view"]), [])).toBe(false);
  });
});

describe("withImplied", () => {
  it("adds the implied views, dedupes and keeps the canonical order", () => {
    expect(withImplied(["staff.manage", "orders.manage", "orders.view", "dashboard.view"])).toEqual(["dashboard.view", "orders.view", "orders.manage", "staff.view", "staff.manage"]);
  });

  it("every implied pair points at a real permission", () => {
    for (const [manage, view] of Object.entries(IMPLIED_PERMISSIONS)) {
      expect(PERMISSIONS).toContain(manage);
      expect(PERMISSIONS).toContain(view);
    }
  });
});

describe("editing a permission set (0023)", () => {
  it("granting a manage permission also grants its view", () => {
    expect(setPermission([], "products.manage", true)).toEqual(["products.view", "products.manage"]);
    expect(setPermission(["dashboard.view"], "staff.manage", true)).toEqual(["dashboard.view", "staff.view", "staff.manage"]);
  });

  it("every implied pair behaves the same way", () => {
    for (const [manage, view] of Object.entries(IMPLIED_PERMISSIONS) as [Permission, Permission][]) {
      expect(setPermission([], manage, true)).toEqual(expect.arrayContaining([manage, view]));
    }
  });

  it("taking away a view takes away the manage that needs it; taking away a manage keeps the view", () => {
    expect(setPermission(["orders.view", "orders.manage"], "orders.view", false)).toEqual([]);
    expect(setPermission(["orders.view", "orders.manage"], "orders.manage", false)).toEqual(["orders.view"]);
  });

  it("orders.manage and fulfilment.manage are independent", () => {
    expect(setPermission([], "fulfilment.manage", true)).toEqual(["fulfilment.manage"]);
    expect(can(account(setPermission([], "fulfilment.manage", true)), "orders.view")).toBe(false);
    expect(can(account(setPermission([], "orders.manage", true)), "fulfilment.manage")).toBe(false);
  });

  it("returns canonical order without duplicates", () => {
    expect(setPermission(["staff.view", "dashboard.view"], "dashboard.view", true)).toEqual(["dashboard.view", "staff.view"]);
  });

  it("diffs two sets and compares them", () => {
    expect(diffPermissions(["orders.view"], ["orders.view", "orders.manage", "dashboard.view"])).toEqual({ added: ["dashboard.view", "orders.manage"], removed: [] });
    expect(diffPermissions(["dashboard.view", "orders.view"], ["orders.view"])).toEqual({ added: [], removed: ["dashboard.view"] });
    expect(samePermissions(["orders.manage"], ["orders.view", "orders.manage"])).toBe(true);
    expect(samePermissions(["orders.view"], [])).toBe(false);
  });

  it("lists the held manage permissions that depend on a view", () => {
    expect(dependentsIn(["inventory.view", "inventory.adjust", "orders.view"], "inventory.view")).toEqual(["inventory.adjust"]);
    expect(dependentsIn(["inventory.view"], "inventory.view")).toEqual([]);
  });
});
