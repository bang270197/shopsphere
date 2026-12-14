import type { StateIconName } from "./orderStateViewModel";

const common = { viewBox: "0 0 24 24", fill: "none", stroke: "currentColor", strokeWidth: 2.2, strokeLinecap: "round", strokeLinejoin: "round", "aria-hidden": true } as const;

/** One pictogram per order state. Decorative: the headline carries the meaning. */
export function OrderStateIcon({ name, className = "size-6" }: { name: StateIconName; className?: string }) {
  switch (name) {
    case "spinner":
      return (
        <svg {...common} className={`${className} animate-spin motion-reduce:animate-none`}>
          <path d="M12 3a9 9 0 1 0 9 9" />
        </svg>
      );
    case "hourglass":
      return (
        <svg {...common} className={className}>
          <path d="M6 3h12M6 21h12M7.5 3v3.5c0 2.2 2.6 3.8 4.5 5.5-1.9 1.7-4.5 3.3-4.5 5.5V21M16.5 3v3.5c0 2.2-2.6 3.8-4.5 5.5 1.9 1.7 4.5 3.3 4.5 5.5V21" />
        </svg>
      );
    case "warning":
      return (
        <svg {...common} className={className}>
          <path d="M12 3.5 2.8 19.5h18.4L12 3.5Z" />
          <path d="M12 10v4.5M12 17.4v.1" />
        </svg>
      );
    case "clock-off":
      return (
        <svg {...common} className={className}>
          <circle cx="12" cy="12" r="9" />
          <path d="M12 7v5l3 2M4.5 4.5l15 15" />
        </svg>
      );
    case "box-x":
      return (
        <svg {...common} className={className}>
          <path d="M4 7.5 12 3l8 4.5v9L12 21l-8-4.5v-9Z" />
          <path d="m9.6 10.6 4.8 4.8M14.4 10.6l-4.8 4.8" />
        </svg>
      );
    case "check":
      return (
        <svg {...common} className={className}>
          <path d="m5 12.5 4.5 4.5L19 7.5" />
        </svg>
      );
    case "package":
      return (
        <svg {...common} className={className}>
          <path d="M4 7.5 12 3l8 4.5v9L12 21l-8-4.5v-9Z" />
          <path d="m4 7.5 8 4.5 8-4.5M12 12v9" />
        </svg>
      );
    case "truck":
      return (
        <svg {...common} className={className}>
          <path d="M2.5 6.5h11v10h-11zM13.5 10h4.2l3 3.2v3.3h-7.2" />
          <circle cx="7" cy="17.5" r="1.8" />
          <circle cx="17" cy="17.5" r="1.8" />
        </svg>
      );
    case "check-double":
      return (
        <svg {...common} className={className}>
          <path d="m2.5 12.5 4.5 4.5L15 8.5M10.5 15.5l1.5 1.5L21.5 8.5" />
        </svg>
      );
    case "x-circle":
      return (
        <svg {...common} className={className}>
          <circle cx="12" cy="12" r="9" />
          <path d="m9 9 6 6M15 9l-6 6" />
        </svg>
      );
  }
}
