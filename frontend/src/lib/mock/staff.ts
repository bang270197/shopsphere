import type { Staff } from "../models/staff";
import { defaultPermissions } from "../permissions";

/** A staff account as the mock database keeps it: the public profile plus a salted digest, never the password. */
export interface StoredStaff extends Staff {
  passwordSalt: string;
  passwordHash: string;
}

/**
 * Seeded back-office accounts. DEMO ONLY (see the frontend README): the mock has no real staff.
 * Only the salted SHA-256 digests below are stored, never the passwords.
 */
export const DEMO_ADMIN_PASSWORD = "quantri123";
export const DEMO_STAFF_PASSWORD = "nhanvien123";

export const DEMO_ADMIN: StoredStaff = {
  id: "s001",
  name: "Lê Hoàng Nam",
  email: "admin@shopsphere.vn",
  phone: "0912000001",
  role: "ADMIN",
  active: true,
  permissions: defaultPermissions("ADMIN"),
  createdAt: "2026-10-01T02:00:00.000Z",
  lastLoginAt: "2026-12-12T01:30:00.000Z",
  passwordSalt: "a1c4e7b09d2f4635b8e1c07a94d3f26b",
  passwordHash: "66cedaef7d76f4b6543582373874a4b09a4fd20e486fcef540a77d65eca37c7f",
};

export const DEMO_STAFF: StoredStaff[] = [
  {
    id: "s002",
    name: "Phạm Thu Hà",
    email: "thuha@shopsphere.vn",
    phone: "0912000002",
    role: "STAFF",
    active: true,
    permissions: defaultPermissions("STAFF"),
    createdAt: "2026-10-05T02:00:00.000Z",
    lastLoginAt: "2026-12-11T08:15:00.000Z",
    passwordSalt: "b27f0d3c58e14a96a1d4e8c3057b92f1",
    passwordHash: "fba16ba2372c28285925dfc72dba2a17d7fab0dfe3290bbd80c32dfa8c83d2c2",
  },
  {
    id: "s003",
    name: "Đỗ Minh Quân",
    email: "minhquan@shopsphere.vn",
    phone: "0912000003",
    role: "STAFF",
    active: true,
    permissions: defaultPermissions("STAFF"),
    createdAt: "2026-10-20T02:00:00.000Z",
    lastLoginAt: null,
    passwordSalt: "c93a6e1f4b8d4c27905f2a7de1b04c68",
    passwordHash: "9468d9f9cccfb078739393ae8cdc1a754788d0b4cc0791904b3b3b05337db54b",
  },
  {
    id: "s004",
    name: "Vũ Thị Lan",
    email: "thilan@shopsphere.vn",
    phone: "0912000004",
    role: "STAFF",
    active: false,
    permissions: defaultPermissions("STAFF"),
    createdAt: "2026-09-15T02:00:00.000Z",
    lastLoginAt: "2026-11-03T10:00:00.000Z",
    passwordSalt: "d4e85b2a7c1f49d3a6b0e93f58c2a71d",
    passwordHash: "2fd176f2ba9c414c0678a32340c35be9cf93db4eea3e6d88d8fa45b42f1cfdca",
  },
];

export const SEEDED_STAFF: StoredStaff[] = [DEMO_ADMIN, ...DEMO_STAFF];
