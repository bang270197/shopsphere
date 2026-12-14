import { PERMISSION_LABEL, STAFF_ADMIN, STAFF_ROLE_LABEL } from "@/lib/labels/admin";
import type { StaffChange } from "@/lib/models/admin";

const H = STAFF_ADMIN.history;

const names = (list: readonly (keyof typeof PERMISSION_LABEL)[]) => list.map((p) => PERMISSION_LABEL[p]).join(", ");

/** A change as lines of Vietnamese text: the headline and, for permissions, what was granted and taken away. */
export function describeChange(change: StaffChange): { headline: string; details: string[] } {
  switch (change.kind) {
    case "PROFILE":
      return { headline: H.profile((change.fields ?? []).map((f) => H.profileFields[f]).join(", ")), details: [] };
    case "ROLE": {
      const details: string[] = [];
      if (change.added?.length) details.push(H.granted(names(change.added)));
      if (change.removed?.length) details.push(H.revoked(names(change.removed)));
      return { headline: H.role(STAFF_ROLE_LABEL[change.fromRole ?? "STAFF"], STAFF_ROLE_LABEL[change.toRole ?? "STAFF"]), details };
    }
    case "PERMISSIONS": {
      const details: string[] = [];
      if (change.added?.length) details.push(H.granted(names(change.added)));
      if (change.removed?.length) details.push(H.revoked(names(change.removed)));
      return { headline: H.permissions, details: details.length ? details : [H.permissionsNone] };
    }
    case "STATUS":
      return { headline: change.active ? H.activated : H.deactivated, details: [] };
  }
}
