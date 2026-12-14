import type { Permission } from "@/lib/models/staff";

/** The functions of the permission editor, in menu order: a group has a "view" permission, a "manage" one, or both. */
export interface PermissionGroup {
  id: string;
  label: string;
  view?: Permission;
  manage?: Permission;
  /** The short verb printed beside the "manage" checkbox. */
  manageVerb?: string;
}

export const PERMISSION_GROUPS: readonly PermissionGroup[] = [
  { id: "dashboard", label: "Tổng quan", view: "dashboard.view" },
  { id: "products", label: "Sản phẩm", view: "products.view", manage: "products.manage", manageVerb: "Quản lý" },
  { id: "categories", label: "Danh mục", manage: "categories.manage", manageVerb: "Quản lý" },
  { id: "inventory", label: "Tồn kho", view: "inventory.view", manage: "inventory.adjust", manageVerb: "Điều chỉnh" },
  { id: "orders", label: "Đơn hàng", view: "orders.view", manage: "orders.manage", manageVerb: "Xử lý" },
  { id: "fulfilment", label: "Xử lý giao hàng", manage: "fulfilment.manage", manageVerb: "Xử lý" },
  { id: "staff", label: "Nhân viên", view: "staff.view", manage: "staff.manage", manageVerb: "Quản lý" },
];
