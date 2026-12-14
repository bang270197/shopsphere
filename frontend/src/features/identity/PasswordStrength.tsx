import { passwordStrength, type PasswordStrength } from "@/lib/api/accountRules";

const LABEL: Record<Exclude<PasswordStrength, "empty">, { text: string; bars: number; tone: string }> = {
  weak: { text: "Yếu", bars: 1, tone: "bg-sale" },
  medium: { text: "Trung bình", bars: 2, tone: "bg-marigold" },
  strong: { text: "Mạnh", bars: 3, tone: "bg-lagoon" },
};

/** Three-step hint under the password. The level is always written out; the bars only echo it. */
export function PasswordStrengthHint({ password }: { password: string }) {
  const level = passwordStrength(password);
  const info = level === "empty" ? null : LABEL[level];
  return (
    <div className="mt-2 flex items-center gap-3" data-testid="password-strength">
      <div aria-hidden="true" className="flex flex-1 gap-1">
        {[1, 2, 3].map((n) => (
          <span key={n} className={`h-1.5 flex-1 rounded-full ${info && n <= info.bars ? info.tone : "bg-line"}`} />
        ))}
      </div>
      <p aria-live="polite" className="min-w-28 text-right text-xs font-medium text-ink-soft">
        {info ? `Độ mạnh: ${info.text}` : "Độ mạnh: chưa nhập"}
      </p>
    </div>
  );
}
