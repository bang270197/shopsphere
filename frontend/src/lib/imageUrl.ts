/**
 * Staff can paste any image address (0019), so a remote one cannot be listed in `next.config`; it is drawn as is,
 * without the image optimizer. Paths that start with "/" are the app's own files and stay optimized.
 */
export function isRemote(url: string): boolean {
  return /^https?:\/\//i.test(url);
}
