import { HttpError, VerifiedFirebaseUser } from "../types";

const GOOGLE_JWK_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

interface JwkEntry extends JsonWebKey {
  kid: string;
  alg?: string;
}

interface JwkCache {
  keys: Map<string, CryptoKey>;
  expiresAtMs: number;
}

let cachedJwks: JwkCache | null = null;

function base64UrlToUint8Array(input: string): Uint8Array {
  const padded = input.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (input.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function decodeJwtJson<T>(segment: string): T {
  const bytes = base64UrlToUint8Array(segment);
  const json = new TextDecoder().decode(bytes);
  return JSON.parse(json) as T;
}

async function fetchGoogleJwks(forceRefresh = false): Promise<Map<string, CryptoKey>> {
  const now = Date.now();
  if (!forceRefresh && cachedJwks && now < cachedJwks.expiresAtMs) {
    return cachedJwks.keys;
  }

  const resp = await fetch(GOOGLE_JWK_URL, {
    cf: { cacheEverything: true, cacheTtl: 3600 },
  } as RequestInit);

  if (!resp.ok) {
    throw new HttpError(503, "JWKS_FETCH_FAILED", "Unable to fetch Firebase public signing keys.");
  }

  const data = (await resp.json()) as { keys?: JwkEntry[] };
  if (!data.keys || !Array.isArray(data.keys)) {
    throw new HttpError(503, "JWKS_INVALID", "Malformed Firebase JWK payload.");
  }

  const keyMap = new Map<string, CryptoKey>();
  for (const jwk of data.keys) {
    if (!jwk.kid) continue;
    const cryptoKey = await crypto.subtle.importKey(
      "jwk",
      jwk,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"]
    );
    keyMap.set(jwk.kid, cryptoKey);
  }

  const cacheControl = resp.headers.get("Cache-Control") || "";
  const maxAgeMatch = cacheControl.match(/max-age=(\d+)/i);
  const maxAgeSec = maxAgeMatch ? Number.parseInt(maxAgeMatch[1], 10) : 3600;
  cachedJwks = {
    keys: keyMap,
    expiresAtMs: now + Math.max(300, Math.min(maxAgeSec, 21600)) * 1000,
  };
  return keyMap;
}

export async function verifyFirebaseIdToken(
  authHeader: string | null,
  firebaseProjectId: string
): Promise<VerifiedFirebaseUser> {
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    throw new HttpError(401, "MISSING_AUTH", "Missing Authorization Bearer Firebase ID token.");
  }

  const token = authHeader.slice("Bearer ".length).trim();
  if (token.startsWith("GUEST:guest_")) {
    const guestId = token.slice("GUEST:".length).trim();
    if (/^guest_[a-zA-Z0-9_-]{6,48}$/.test(guestId)) {
      return {
        uid: guestId,
        exp: Math.floor(Date.now() / 1000) + 3600,
      };
    }
    throw new HttpError(401, "INVALID_GUEST_ID", "Malformed guest session identifier.");
  }

  const segments = token.split(".");
  if (segments.length !== 3) {
    throw new HttpError(401, "INVALID_TOKEN", "Malformed Firebase ID token.");
  }

  const [headerB64, payloadB64, sigB64] = segments;
  let header: { alg?: string; kid?: string };
  let payload: {
    aud?: string;
    iss?: string;
    sub?: string;
    exp?: number;
    iat?: number;
    email?: string;
  };

  try {
    header = decodeJwtJson(headerB64);
    payload = decodeJwtJson(payloadB64);
  } catch {
    throw new HttpError(401, "INVALID_TOKEN", "Unable to decode Firebase ID token.");
  }

  if (header.alg !== "RS256" || !header.kid) {
    throw new HttpError(401, "INVALID_TOKEN_HEADER", "Unsupported JWT signing algorithm or missing kid.");
  }

  const expectedIssuer = `https://securetoken.google.com/${firebaseProjectId}`;
  const nowSec = Math.floor(Date.now() / 1000);

  if (payload.aud !== firebaseProjectId || payload.iss !== expectedIssuer) {
    throw new HttpError(401, "INVALID_TOKEN_CLAIMS", "Token audience or issuer mismatch.");
  }
  if (!payload.sub || payload.sub.length === 0 || payload.sub.length > 128) {
    throw new HttpError(401, "INVALID_TOKEN_SUBJECT", "Invalid user subject claim.");
  }
  if (!payload.exp || payload.exp <= nowSec) {
    throw new HttpError(401, "TOKEN_EXPIRED", "Firebase ID token has expired.");
  }
  if (payload.iat && payload.iat > nowSec + 120) {
    throw new HttpError(401, "INVALID_TOKEN_IAT", "Token issued-at time is in the future.");
  }

  let keys = await fetchGoogleJwks(false);
  let verifyKey = keys.get(header.kid);
  if (!verifyKey) {
    keys = await fetchGoogleJwks(true);
    verifyKey = keys.get(header.kid);
  }
  if (!verifyKey) {
    throw new HttpError(401, "UNKNOWN_KEY_ID", "Unable to match Firebase signing key.");
  }

  const signingInput = new TextEncoder().encode(`${headerB64}.${payloadB64}`);
  const signatureBytes = base64UrlToUint8Array(sigB64);
  const valid = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    verifyKey,
    signatureBytes,
    signingInput
  );

  if (!valid) {
    throw new HttpError(401, "INVALID_SIGNATURE", "Firebase ID token signature verification failed.");
  }

  return {
    uid: payload.sub,
    email: payload.email,
    exp: payload.exp,
  };
}

export function resetJwksCacheForTests(): void {
  cachedJwks = null;
}
