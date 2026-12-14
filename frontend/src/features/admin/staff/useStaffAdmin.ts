"use client";

import { getStaff, listStaff, listStaffChanges } from "@/lib/api";
import type { StaffChange, StaffListQuery, StaffListResult } from "@/lib/models/admin";
import type { Staff } from "@/lib/models/staff";
import { useAdminRead, type Load } from "../shared/useAdminRead";

export function useStaffList(query: StaffListQuery): Load<StaffListResult> & { reload: () => void } {
  return useAdminRead(() => listStaff(query), JSON.stringify(query));
}

export interface StaffAccountData {
  staff: Staff;
  changes: StaffChange[];
}

/** One account with its change history, re-read whenever the stored accounts change (this tab or another). */
export function useStaffAccount(id: string): Load<StaffAccountData> & { reload: () => void } {
  return useAdminRead(async () => ({ staff: await getStaff(id), changes: await listStaffChanges(id) }), id);
}
