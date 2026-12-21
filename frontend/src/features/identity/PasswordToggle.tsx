"use client";

import { EyeIcon, EyeOffIcon } from "@/components/Icons";

interface PasswordToggleProps {
  shown: boolean;
  onToggle: () => void;
  /** id of the password input this button controls. */
  controls: string;
}

/** Eye button pinned to the right edge of a password input and centred on its own height; open eye = hidden (click to show). */
export function PasswordToggle({ shown, onToggle, controls }: PasswordToggleProps) {
  return (
    <button
      type="button"
      onClick={onToggle}
      aria-pressed={shown}
      aria-controls={controls}
      aria-label={shown ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
      className="absolute inset-y-0 right-0 grid w-11 place-items-center rounded-tile text-ink-soft hover:text-lagoon focus-visible:text-lagoon"
    >
      {shown ? <EyeOffIcon /> : <EyeIcon />}
    </button>
  );
}
