import { createRemoteJWKSet, jwtVerify, type JWTVerifyGetKey } from 'jose';

/** Who a request comes from, as Firebase Auth says. */
export type Identity = { uid: string; email?: string; emailVerified: boolean; name?: string };

export type Verifier = (token: string) => Promise<Identity>;

/** Google's public keys for Firebase ID tokens (fetched and cached by jose). */
export const FIREBASE_JWKS = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';

/**
 * Checks a Firebase ID token the way the Admin SDK does: RS256 signed by Google, issued for
 * this project, not expired, with a user id. No Firebase Admin SDK or service account needed.
 */
export function firebaseVerifier(projectId: string, keys: JWTVerifyGetKey = createRemoteJWKSet(new URL(FIREBASE_JWKS))): Verifier {
  return async (token: string) => {
    const { payload } = await jwtVerify(token, keys, {
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
      algorithms: ['RS256'],
      clockTolerance: 60,
    });
    const uid = payload.sub;
    if (!uid || uid.length > 128) throw new Error('token has no user');
    if (typeof payload.auth_time === 'number' && payload.auth_time > Date.now() / 1000 + 300) throw new Error('auth_time in the future');
    return {
      uid,
      email: typeof payload.email === 'string' ? payload.email : undefined,
      emailVerified: payload.email_verified === true,
      name: typeof payload.name === 'string' ? payload.name : undefined,
    };
  };
}

/** "Bearer abc" -> "abc". */
export function bearer(header: string | undefined): string | undefined {
  const m = /^Bearer\s+(\S+)$/i.exec(header ?? '');
  return m?.[1];
}
