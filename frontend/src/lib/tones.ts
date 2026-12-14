import type { Tone } from "./models/catalog";

/** Static class names per tone (kept literal so Tailwind can see them). */
export const TONE_CLASSES: Record<Tone, { bg: string; fg: string }> = {
  sky: { bg: "bg-sky-soft", fg: "text-sky-deep" },
  indigo: { bg: "bg-indigo-soft", fg: "text-indigo-deep" },
  teal: { bg: "bg-teal-soft", fg: "text-teal-deep" },
  amber: { bg: "bg-amber-soft", fg: "text-amber-deep" },
  rose: { bg: "bg-rose-soft", fg: "text-rose-deep" },
  peach: { bg: "bg-peach-soft", fg: "text-peach-deep" },
  green: { bg: "bg-green-soft", fg: "text-green-deep" },
  slate: { bg: "bg-slate-soft", fg: "text-slate-deep" },
};
