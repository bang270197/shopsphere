"use client";

import { getFulfilmentBoard } from "@/lib/api";
import type { FulfilmentBoard } from "@/lib/models/admin";
import { useAdminRead, type Load } from "../shared/useAdminRead";

/** Reads the board through the permission-checked adapter; again whenever the mock database changes (an order confirmed, a step taken in another tab). */
export function useFulfilmentBoard(): Load<FulfilmentBoard> & { reload: () => void } {
  return useAdminRead(() => getFulfilmentBoard(), "fulfilment");
}
