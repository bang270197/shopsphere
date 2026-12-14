import type { Product } from "@/lib/models/catalog";
import { isOptionAvailable, optionGroups, optionUnavailableReason, type Selection } from "./offer";

interface VariantPickerProps {
  product: Product;
  selection: Selection;
  onSelect: (name: string, value: string) => void;
}

/** One chip group per option. Chips that cannot lead to an in-stock variant are disabled, not hidden. */
export function VariantPicker({ product, selection, onSelect }: VariantPickerProps) {
  return (
    <div className="space-y-4">
      {optionGroups(product).map((group) => (
        <fieldset key={group.name} data-option-group={group.name} className="min-w-0">
          <legend className="mb-2 text-sm font-semibold">
            {group.name}
            {selection[group.name] && <span className="ml-1.5 font-normal text-ink-soft">{selection[group.name]}</span>}
          </legend>
          <div className="flex flex-wrap gap-2">
            {group.values.map((value) => {
              const selected = selection[group.name] === value;
              const available = isOptionAvailable(product, selection, group.name, value);
              const disabled = !available && !selected;
              return (
                <button
                  key={value}
                  type="button"
                  disabled={disabled}
                  aria-pressed={selected}
                  title={disabled ? optionUnavailableReason(product, selection, group.name, value) : undefined}
                  onClick={() => onSelect(group.name, value)}
                  className={`min-h-11 min-w-12 rounded-tile border-2 px-4 py-2 text-sm font-medium ${
                    selected
                      ? "border-lagoon bg-lagoon-soft text-lagoon-deep"
                      : disabled
                        ? "cursor-not-allowed border-dashed border-line bg-mist text-ink-soft/60 line-through"
                        : "border-line bg-shell text-ink hover:border-lagoon"
                  }`}
                >
                  {value}
                  {disabled && <span className="sr-only"> ({optionUnavailableReason(product, selection, group.name, value)})</span>}
                </button>
              );
            })}
          </div>
        </fieldset>
      ))}
    </div>
  );
}
