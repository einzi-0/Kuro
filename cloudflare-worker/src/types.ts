export interface Env {
  MEDIA_BUCKET: R2Bucket;

  // Non-secret config vars from wrangler.toml
  FIREBASE_PROJECT_ID: string;
  FIRESTORE_DATABASE_ID: string;
  R2_BUCKET_NAME: string;
  MAX_UPLOAD_BYTES?: string;
  DEFAULT_RETENTION_HOURS?: string;
  PART_URL_TTL_SECONDS?: string;
  PLAYBACK_URL_TTL_SECONDS?: string;
  CAST_URL_TTL_SECONDS?: string;

  // Encrypted Worker Secrets (wrangler secret put)
  R2_ACCOUNT_ID: string;
  R2_ACCESS_KEY_ID: string;
  R2_SECRET_ACCESS_KEY: string;
  FIREBASE_SERVICE_ACCOUNT_JSON: string;
}

export interface VerifiedFirebaseUser {
  uid: string;
  email?: string;
  exp: number;
}

export interface FirestoreWatchRoom {
  roomCode: string;
  hostUid: string;
  status: string;
  memberUids: string[];
  mediaSourceType: string;
  r2MediaId: string;
  r2Status: string;
  r2ExpiresAtMs: number;
}

export class HttpError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string
  ) {
    super(message);
    this.name = "HttpError";
  }
}

export function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

export function parseIntEnv(raw: string | undefined, fallback: number): number {
  if (!raw) return fallback;
  const parsed = Number.parseInt(raw, 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}

const ROOM_CODE_REGEX = /^[A-Z0-9_-]{4,12}$/;
const MEDIA_ID_REGEX = /^[a-zA-Z0-9_-]{8,64}$/;

export function validateRoomCode(raw: string): string {
  const clean = raw.trim().toUpperCase();
  if (!ROOM_CODE_REGEX.test(clean)) {
    throw new HttpError(400, "INVALID_ROOM_CODE", "Room code must be 4-12 alphanumeric characters.");
  }
  return clean;
}

export function validateMediaId(raw: string): string {
  const clean = raw.trim();
  if (!MEDIA_ID_REGEX.test(clean)) {
    throw new HttpError(400, "INVALID_MEDIA_ID", "Invalid media identifier.");
  }
  return clean;
}

export function buildRoomMediaObjectKey(roomCode: string, mediaId: string): string {
  return `rooms/${validateRoomCode(roomCode)}/${validateMediaId(mediaId)}`;
}
