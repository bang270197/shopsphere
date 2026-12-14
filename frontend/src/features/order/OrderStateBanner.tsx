import Link from "next/link";
import { formatCountdown } from "@/lib/format";
import { OrderStateIcon } from "./OrderStateIcon";
import type { OrderAction, OrderStateViewModel, StateTone } from "./orderStateViewModel";

interface ToneStyle {
  box: string;
  disc: string;
  text: string;
  soft: string;
}

/** Tone is only one of three signals: the icon and the headline say the same thing. */
const TONE: Record<StateTone, ToneStyle> = {
  neutral: { box: "bg-shell ring-line", disc: "bg-lagoon-soft text-lagoon", text: "text-ink", soft: "text-ink-soft" },
  amber: { box: "bg-amber-soft ring-amber-deep/25", disc: "bg-shell text-amber-deep", text: "text-ink", soft: "text-ink-soft" },
  "red-soft": { box: "bg-sale-soft ring-sale/25", disc: "bg-shell text-sale-deep", text: "text-ink", soft: "text-ink-soft" },
  "muted-red": { box: "bg-slate-soft ring-line", disc: "bg-rose-soft text-rose-deep", text: "text-ink", soft: "text-ink-soft" },
  red: { box: "bg-sale-soft ring-sale/50", disc: "bg-sale text-shell", text: "text-ink", soft: "text-ink-soft" },
  lagoon: { box: "bg-lagoon-soft ring-lagoon/25", disc: "bg-lagoon text-shell", text: "text-ink", soft: "text-ink-soft" },
  "lagoon-deep": { box: "bg-lagoon-deep ring-lagoon-deep", disc: "bg-shell text-lagoon-deep", text: "text-shell", soft: "text-shell/85" },
  "neutral-red": { box: "bg-mist ring-line", disc: "bg-shell text-sale-deep ring-1 ring-sale/30", text: "text-ink", soft: "text-ink-soft" },
};

const ACTION_STYLE: Record<OrderAction["emphasis"], string> = {
  primary: "bg-lagoon px-6 text-shell hover:bg-lagoon-deep",
  secondary: "border-2 border-line bg-shell px-6 text-ink hover:bg-mist",
  quiet: "px-1 text-lagoon underline-offset-4 hover:underline",
};
/** On the deep-teal banner the lagoon button would vanish into it, so actions invert. */
const DEEP_ACTION_STYLE: Record<OrderAction["emphasis"], string> = {
  primary: "bg-shell px-6 text-lagoon-deep hover:bg-lagoon-soft",
  secondary: "border-2 border-shell/60 bg-transparent px-6 text-shell hover:bg-shell/10",
  quiet: "px-1 text-shell underline underline-offset-4",
};
const ACTION_BASE = "inline-grid min-h-11 place-items-center rounded-tile text-sm font-semibold";

function ActionItem({ action, onCancel, onDeepTone }: { action: OrderAction; onCancel?: () => void; onDeepTone: boolean }) {
  const style = onDeepTone ? DEEP_ACTION_STYLE[action.emphasis] : ACTION_STYLE[action.emphasis];
  const className = `${ACTION_BASE} ${style}`;
  if (action.kind === "link" && action.href) {
    return (
      <Link href={action.href} className={className}>
        {action.label}
      </Link>
    );
  }
  return (
    <button type="button" onClick={onCancel} className={className}>
      {action.label}
    </button>
  );
}

/** The hold as a perforated stub: the one memorable element of the pending states. */
function CountdownStub({ remainingMs }: { remainingMs: number }) {
  return (
    <div className="shrink-0 border-t-2 border-dashed border-ink/20 pt-3 text-center md:border-l-2 md:border-t-0 md:pl-6 md:pt-0">
      <p className="text-xs font-medium text-ink-soft">Giữ hàng còn lại</p>
      <p role="timer" aria-live="off" aria-label="Thời gian giữ hàng còn lại" data-testid="hold-countdown" className="font-display text-4xl font-bold leading-tight tabular-nums text-ink">
        {formatCountdown(remainingMs)}
      </p>
      <p className="text-xs text-ink-soft">phút : giây</p>
    </div>
  );
}

interface BannerProps {
  model: OrderStateViewModel;
  code: string;
  /** Opens the cancel confirmation. Without it the cancel button does nothing (state gallery). */
  onCancel?: () => void;
  /** The page's own `h1` by default; a list of banners (the gallery) uses a lower level. */
  headingAs?: "h1" | "h2" | "h3";
  /** The detail page draws its own actions block and heading with the code; the banner then shows neither. */
  detail?: boolean;
  /** In `detail` mode, still draw the model's actions (the tracking screen offers only "pay", already filtered in the model). */
  showActions?: boolean;
}

/**
 * The state banner: icon, headline, honest detail, hold countdown and the actions this state allows.
 * The headline sits in a polite live region so a screen reader announces a state change.
 */
export function OrderStateBanner({ model, code, onCancel, headingAs: Heading = "h1", detail = false, showActions = false }: BannerProps) {
  const tone = TONE[model.tone];
  const deep = model.tone === "lagoon-deep";
  const buttons = model.actions.filter((a) => a.emphasis !== "quiet");
  const links = model.actions.filter((a) => a.emphasis === "quiet");
  return (
    <section aria-label="Trạng thái hiện tại của đơn hàng" data-state={model.state} className={`rounded-slot p-4 ring-1 md:p-5 ${tone.box}`}>
      <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">
        <div className="flex min-w-0 items-start gap-4">
          <span className={`grid size-11 shrink-0 place-items-center rounded-full ${tone.disc}`}>
            <OrderStateIcon name={model.icon} />
          </span>
          <div className="min-w-0">
            <div aria-live="polite" aria-atomic="true">
              <Heading className={`font-display text-xl font-bold tracking-tight md:text-2xl ${tone.text}`}>{model.headline}</Heading>
            </div>
            {model.detail && <p className={`mt-1 text-sm leading-6 ${tone.soft}`}>{model.detail}</p>}
            {model.notes.map((note) => (
              <p key={note} className={`mt-1 text-sm leading-6 ${tone.soft}`}>
                {note}
              </p>
            ))}
            {model.latePaymentNotice && (
              <p data-testid="late-payment-notice" className="mt-2 rounded-tile bg-shell px-3 py-2 text-sm leading-6 text-ink ring-1 ring-line">
                {model.latePaymentNotice}
              </p>
            )}
            {!detail && (
              <p className={`mt-1 text-sm ${tone.soft}`}>
                Mã đơn hàng: <span data-testid="order-code" className={`font-semibold ${tone.text}`}>{code}</span>
              </p>
            )}
          </div>
        </div>
        {model.countdown && <CountdownStub remainingMs={model.countdown.remainingMs} />}
      </div>
      {(!detail || (showActions && model.actions.length > 0)) && (
        <div className="mt-4 flex flex-wrap items-center gap-x-4 gap-y-2">
          {buttons.map((a) => (
            <ActionItem key={a.id} action={a} onCancel={onCancel} onDeepTone={deep} />
          ))}
          {links.map((a) => (
            <ActionItem key={a.id} action={a} onDeepTone={deep} />
          ))}
        </div>
      )}
    </section>
  );
}
