import type { FormState } from "./productForm";

/** What every section of the product form receives: the state, how to change it, and the field errors by key. */
export interface SectionProps {
  state: FormState;
  /** Merges a patch into the form and clears the errors under the given keys. */
  change: (patch: Partial<FormState>, clear?: readonly string[]) => void;
  /** Applies a pure state change (groups, variants, row moves) and clears the errors under the given keys. */
  edit: (fn: (state: FormState) => FormState, clear?: readonly string[]) => void;
  errors: Record<string, string>;
  /** False hides every control that changes the list (add, remove, move); the fields themselves are disabled by the form. */
  canManage: boolean;
  mode: "create" | "edit";
}
