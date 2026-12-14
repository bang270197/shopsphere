/** Flash-sale slots are two hours long, aligned to even local hours. */
export const SLOT_HOURS = 2;

/** Seconds left in the slot that contains `now`. */
export function secondsLeftInSlot(now: Date): number {
  const slotMs = SLOT_HOURS * 3_600_000;
  const startOfDay = new Date(now);
  startOfDay.setHours(0, 0, 0, 0);
  const elapsed = now.getTime() - startOfDay.getTime();
  return Math.max(0, Math.ceil((slotMs - (elapsed % slotMs)) / 1000));
}

/** Splits seconds into zero-padded clock parts. */
export function clockParts(totalSeconds: number): { h: string; m: string; s: string } {
  const pad = (n: number) => String(n).padStart(2, "0");
  return {
    h: pad(Math.floor(totalSeconds / 3600)),
    m: pad(Math.floor((totalSeconds % 3600) / 60)),
    s: pad(totalSeconds % 60),
  };
}
