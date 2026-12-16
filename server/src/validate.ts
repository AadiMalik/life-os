/** Small input checks: the server only ever accepts what it needs, at sizes it expects. */

const BASE64 = /^[A-Za-z0-9+/_-]+={0,2}$/;

export function isB64(v: unknown, maxLen: number): v is string {
  return typeof v === 'string' && v.length > 0 && v.length <= maxLen && BASE64.test(v);
}

export function isUid(v: unknown): v is string {
  return typeof v === 'string' && v.length > 0 && v.length <= 128 && /^[A-Za-z0-9_-]+$/.test(v);
}

export function isClientId(v: unknown): v is string {
  return typeof v === 'string' && v.length > 0 && v.length <= 64 && /^[A-Za-z0-9_-]+$/.test(v);
}

export function isKeyId(v: unknown): v is number {
  return typeof v === 'number' && Number.isInteger(v) && v >= 0 && v <= 0xffffff;
}

export function isHash(v: unknown): v is string {
  return typeof v === 'string' && /^[0-9a-f]{64}$/.test(v);
}

/** Public keys are 33 bytes (base64 ~44 chars); signatures 64 bytes. Leave room for other encodings. */
export const KEY_LEN = 128;
export const SIG_LEN = 256;
/** A text message envelope; photos and files go through media upload, not the socket. */
export const BODY_LEN = 96 * 1024;
