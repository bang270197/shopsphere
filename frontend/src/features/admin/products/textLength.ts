/** Characters that count against a limit: runs of spaces collapse and the ends are trimmed, as the adapter stores them. */
export const cleanedLength = (text: string): number => text.replace(/\s+/g, " ").trim().length;
