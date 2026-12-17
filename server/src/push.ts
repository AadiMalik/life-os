import { importPKCS8, SignJWT } from 'jose';

/** Result of one wake-up push: `gone` means the token is dead (app removed, signed out) and should be forgotten. */
export type PushResult = 'ok' | 'gone' | 'error';

/** Wakes a phone so it connects and fetches its (encrypted) messages. The push itself carries no content. */
export type Pusher = { wake(token: string): Promise<PushResult> };

export type ServiceAccount = { project_id: string; client_email: string; private_key: string };

type Fetch = typeof fetch;

const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';
const TOKEN_URL = 'https://oauth2.googleapis.com/token';

/**
 * Firebase Cloud Messaging (HTTP v1), free. Signs in with the project's service account
 * (a JWT exchanged for an access token, kept until shortly before it expires).
 */
export function fcmPusher(sa: ServiceAccount, fetchFn: Fetch = fetch, now: () => number = Date.now): Pusher {
  let cached: { token: string; until: number } | undefined;

  async function accessToken(): Promise<string> {
    if (cached && cached.until > now()) return cached.token;
    const key = await importPKCS8(sa.private_key, 'RS256');
    const iat = Math.floor(now() / 1000);
    const assertion = await new SignJWT({ scope: SCOPE })
      .setProtectedHeader({ alg: 'RS256', typ: 'JWT' })
      .setIssuer(sa.client_email).setAudience(TOKEN_URL).setIssuedAt(iat).setExpirationTime(iat + 3600)
      .sign(key);
    const res = await fetchFn(TOKEN_URL, {
      method: 'POST',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion }).toString(),
    });
    if (!res.ok) throw new Error(`token exchange failed: ${res.status}`);
    const j = await res.json() as { access_token: string; expires_in?: number };
    cached = { token: j.access_token, until: now() + Math.max(60, (j.expires_in ?? 3600) - 120) * 1000 };
    return j.access_token;
  }

  return {
    async wake(token: string): Promise<PushResult> {
      try {
        const res = await fetchFn(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(sa.project_id)}/messages:send`, {
          method: 'POST',
          headers: { 'content-type': 'application/json', authorization: `Bearer ${await accessToken()}` },
          body: JSON.stringify({
            message: { token, data: { type: 'wake' }, android: { priority: 'HIGH', collapse_key: 'chat', ttl: '604800s' } },
          }),
        });
        if (res.ok) return 'ok';
        if (res.status === 401) cached = undefined;
        const text = await res.text();
        if (res.status === 404 || text.includes('UNREGISTERED') || (res.status === 400 && text.includes('registration token'))) return 'gone';
        return 'error';
      } catch {
        return 'error';
      }
    },
  };
}
