import { initials } from "./initials";

/** Initials on a lagoon disc. No upload: the name is the only input. */
export function Avatar({ name, className = "size-12 text-base" }: { name: string; className?: string }) {
  return (
    <span aria-hidden="true" className={`grid shrink-0 place-items-center rounded-full bg-lagoon font-display font-bold text-shell ${className}`}>
      {initials(name)}
    </span>
  );
}
