import { createHmac } from 'node:crypto';

/** coturn with `use-auth-secret`: short-lived credentials made from a shared secret, nothing stored. */
export type TurnConfig = { secret: string; urls: string[]; ttlSec?: number };

/** Free public STUN, enough when neither phone is behind a strict NAT. */
export const PUBLIC_STUN = ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'];

export type IceServers = { iceServers: { urls: string[]; username?: string; credential?: string }[]; ttl: number };

export function iceServers(uid: string, nowMs: number, turn?: TurnConfig): IceServers {
  if (!turn) return { iceServers: [{ urls: PUBLIC_STUN }], ttl: 24 * 3600 };
  const ttl = turn.ttlSec ?? 12 * 3600;
  const username = `${Math.floor(nowMs / 1000) + ttl}:${uid}`;
  const credential = createHmac('sha1', turn.secret).update(username).digest('base64');
  return { iceServers: [{ urls: PUBLIC_STUN }, { urls: turn.urls, username, credential }], ttl };
}

/** TURN_SECRET + TURN_URLS ("turn:turn.example.com:3478?transport=udp,turns:turn.example.com:5349"). */
export function turnFromEnv(env: Record<string, string | undefined>): TurnConfig | undefined {
  const secret = env.TURN_SECRET?.trim();
  const urls = (env.TURN_URLS ?? '').split(',').map((s) => s.trim()).filter(Boolean);
  if (!secret || urls.length === 0) return undefined;
  return { secret, urls };
}
