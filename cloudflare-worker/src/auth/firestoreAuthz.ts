import { Env, FirestoreWatchRoom, HttpError } from "../types";

interface ServiceAccountKey {
  client_email: string;
  private_key: string;
  token_uri?: string;
}

interface CachedAccessToken {
  accessToken: string;
  expiresAtMs: number;
}

let cachedToken: CachedAccessToken | null = null;

function toBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function encodeJsonBase64Url(obj: unknown): string {
  return toBase64Url(new TextEncoder().encode(JSON.stringify(obj)));
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const cleaned = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(cleaned);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function getGoogleAccessToken(env: Env): Promise<string> {
  const now = Date.now();
  if (cachedToken && now < cachedToken.expiresAtMs - 120_000) {
    return cachedToken.accessToken;
  }

  let sa: ServiceAccountKey;
  try {
    sa = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON) as ServiceAccountKey;
  } catch {
    throw new HttpError(500, "SERVER_MISCONFIGURED", "Invalid FIREBASE_SERVICE_ACCOUNT_JSON secret.");
  }

  if (!sa.client_email || !sa.private_key) {
    throw new HttpError(500, "SERVER_MISCONFIGURED", "Missing service account email or private key.");
  }

  const tokenUri = sa.token_uri || "https://oauth2.googleapis.com/token";
  const nowSec = Math.floor(now / 1000);
  const headerB64 = encodeJsonBase64Url({ alg: "RS256", typ: "JWT" });
  const claimB64 = encodeJsonBase64Url({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/datastore",
    aud: tokenUri,
    iat: nowSec,
    exp: nowSec + 3600,
  });

  const signingInput = `${headerB64}.${claimB64}`;
  const privateKey = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    privateKey,
    new TextEncoder().encode(signingInput)
  );
  const assertion = `${signingInput}.${toBase64Url(new Uint8Array(sigBuf))}`;

  const tokenResp = await fetch(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });

  if (!tokenResp.ok) {
    throw new HttpError(503, "GOOGLE_AUTH_FAILED", `Unable to authenticate Firestore service account (${tokenResp.status}).`);
  }

  const tokenData = (await tokenResp.json()) as { access_token?: string; expires_in?: number };
  if (!tokenData.access_token) {
    throw new HttpError(503, "GOOGLE_AUTH_FAILED", "Google OAuth2 response missing access_token.");
  }

  cachedToken = {
    accessToken: tokenData.access_token,
    expiresAtMs: now + (tokenData.expires_in ?? 3600) * 1000,
  };
  return cachedToken.accessToken;
}

interface FirestoreFieldValue {
  stringValue?: string;
  integerValue?: string;
  arrayValue?: { values?: FirestoreFieldValue[] };
}

interface FirestoreDocResponse {
  fields?: Record<string, FirestoreFieldValue>;
}

export async function fetchWatchRoom(env: Env, roomCode: string): Promise<FirestoreWatchRoom | null> {
  const accessToken = await getGoogleAccessToken(env);
  const url =
    `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}` +
    `/databases/${encodeURIComponent(env.FIRESTORE_DATABASE_ID)}` +
    `/documents/rooms/${encodeURIComponent(roomCode)}`;

  const resp = await fetch(url, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });

  if (resp.status === 404) {
    return null;
  }
  if (!resp.ok) {
    throw new HttpError(503, "FIRESTORE_LOOKUP_FAILED", `Firestore room lookup failed (${resp.status}).`);
  }

  const doc = (await resp.json()) as FirestoreDocResponse;
  const f = doc.fields || {};
  const memberValues = f.memberUids?.arrayValue?.values || [];
  const memberUids = memberValues
    .map((v) => v.stringValue)
    .filter((v): v is string => typeof v === "string" && v.length > 0);

  return {
    roomCode: f.roomCode?.stringValue || roomCode,
    hostUid: f.hostUid?.stringValue || "",
    status: f.status?.stringValue || "ENDED",
    memberUids,
    mediaSourceType: f.mediaSourceType?.stringValue || "DIRECT",
    r2MediaId: f.r2MediaId?.stringValue || "",
    r2Status: f.r2Status?.stringValue || "NONE",
    r2ExpiresAtMs: Number.parseInt(f.r2ExpiresAtMs?.integerValue || "0", 10) || 0,
  };
}

export function assertHostAuthorization(
  room: FirestoreWatchRoom | null,
  uid: string,
  allowEnded = false
): FirestoreWatchRoom {
  if (!room) {
    throw new HttpError(404, "ROOM_NOT_FOUND", "Watch room does not exist.");
  }
  if (room.hostUid !== uid) {
    throw new HttpError(403, "HOST_REQUIRED", "Only the Watch Room host can manage R2 media.");
  }
  if (!allowEnded && room.status !== "ACTIVE") {
    throw new HttpError(403, "ROOM_ENDED", "Watch room is no longer active.");
  }
  return room;
}

export function assertMemberPlaybackAuthorization(
  room: FirestoreWatchRoom | null,
  uid: string,
  mediaId: string
): FirestoreWatchRoom {
  if (!room) {
    throw new HttpError(404, "ROOM_NOT_FOUND", "Watch room does not exist.");
  }
  if (room.status !== "ACTIVE") {
    throw new HttpError(403, "ROOM_ENDED", "Watch room has ended.");
  }
  if (!room.memberUids.includes(uid)) {
    throw new HttpError(403, "NOT_ROOM_MEMBER", "You must be a member of this Watch Room to stream its media.");
  }
  if (room.r2MediaId !== mediaId || room.r2Status !== "READY") {
    throw new HttpError(404, "MEDIA_NOT_READY", "Requested R2 media is not ready or no longer active in this room.");
  }
  if (room.r2ExpiresAtMs > 0 && Date.now() >= room.r2ExpiresAtMs) {
    throw new HttpError(410, "MEDIA_EXPIRED", "Watch party media retention window has expired.");
  }
  return room;
}
