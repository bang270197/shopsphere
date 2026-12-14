/**
 * MOCK-ONLY password hashing. The mock adapter never stores a plaintext password: it keeps a random salt
 * and a salted SHA-256 digest (`crypto.subtle`). A fast hash is NOT acceptable for real credentials; the
 * real backend uses a slow, adaptive hash (bcrypt or argon2) and issues a stateless JWT.
 */

const encoder = new TextEncoder();

function toHex(bytes: ArrayBuffer | Uint8Array): string {
  return [...new Uint8Array(bytes)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** A fresh random salt, hex encoded (16 bytes). */
export function newSalt(): string {
  return toHex(globalThis.crypto.getRandomValues(new Uint8Array(16)));
}

/** Salted SHA-256 digest, hex encoded. Needs a secure context (https or localhost) for `crypto.subtle`. */
export async function hashPassword(password: string, salt: string): Promise<string> {
  const subtle = globalThis.crypto?.subtle;
  if (!subtle) throw new Error("crypto.subtle is unavailable: open the app over https or on localhost.");
  return toHex(await subtle.digest("SHA-256", encoder.encode(`${salt}:${password}`)));
}

/** Compares two digests without exiting at the first different character. */
export function digestsMatch(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
