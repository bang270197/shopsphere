import type { ArtIcon } from "@/lib/models/catalog";

const PATHS: Record<ArtIcon, React.ReactNode> = {
  phone: (
    <>
      <rect x="15" y="5" width="18" height="38" rx="4" />
      <path d="M21 37h6M21 10h6" />
    </>
  ),
  laptop: (
    <>
      <rect x="9" y="11" width="30" height="21" rx="2" />
      <path d="M4 37h40M4 37l2-5h36l2 5" />
    </>
  ),
  audio: (
    <>
      <path d="M10 30v-6a14 14 0 0 1 28 0v6" />
      <rect x="7" y="28" width="8" height="13" rx="3" />
      <rect x="33" y="28" width="8" height="13" rx="3" />
    </>
  ),
  home: (
    <>
      <path d="M9 23h30v13a5 5 0 0 1-5 5H14a5 5 0 0 1-5-5z" />
      <path d="M13 23c0-6 4-10 11-10s11 4 11 10M24 13V8M5 28h4M39 28h4" />
    </>
  ),
  fashion: (
    <path d="M17 7 5 13l4 8 6-2v23h18V19l6 2 4-8-12-6c-1 3-3 5-7 5s-6-2-7-5z" />
  ),
  baby: (
    <>
      <rect x="16" y="17" width="16" height="25" rx="5" />
      <path d="M19 17v-4h10v4M22 13V7h4v6M16 26h6M16 32h6" />
    </>
  ),
  health: (
    <>
      <path d="M24 41S7 31 7 19a8.5 8.5 0 0 1 17-2 8.5 8.5 0 0 1 17 2c0 12-17 22-17 22z" />
      <path d="M24 18v10M19 23h10" />
    </>
  ),
  book: (
    <>
      <path d="M6 9h14a4 4 0 0 1 4 4v28a3 3 0 0 0-3-3H6z" />
      <path d="M42 9H28a4 4 0 0 0-4 4v28a3 3 0 0 1 3-3h15z" />
    </>
  ),
};

/** Line pictogram drawn in `currentColor`; used for category shortcuts and placeholder artwork. */
export function CategoryIcon({ icon, className = "" }: { icon: ArtIcon; className?: string }) {
  return (
    <svg
      viewBox="0 0 48 48"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className={className}
    >
      {PATHS[icon]}
    </svg>
  );
}
