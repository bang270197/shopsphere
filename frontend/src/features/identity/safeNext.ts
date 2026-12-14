/** Where to go after signing in: a same-site path only (never `//host`, a scheme or a backslash trick). */
export function safeNextPath(next: string | undefined | null, fallback = "/"): string {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.includes("\\") || /[\u0000-\u001f\u007f]/.test(next)) return fallback;
  // Going back to a sign-in or sign-up screen would loop.
  if (/^\/(dang-nhap|dang-ky)(?:[/?#]|$)/.test(next)) return fallback;
  return next;
}

export function signInHref(next: string): string {
  return `/dang-nhap?next=${encodeURIComponent(next)}`;
}

/** The sign-up link that keeps the visitor's destination. */
export function signUpHref(next: string | undefined): string {
  const safe = safeNextPath(next, "");
  return safe ? `/dang-ky?next=${encodeURIComponent(safe)}` : "/dang-ky";
}

/** The sign-in link that keeps the visitor's destination. */
export function signInLink(next: string | undefined): string {
  const safe = safeNextPath(next, "");
  return safe ? signInHref(safe) : "/dang-nhap";
}
