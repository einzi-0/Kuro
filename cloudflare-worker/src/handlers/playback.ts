import { assertMemberPlaybackAuthorization, fetchWatchRoom } from "../auth/firestoreAuthz";
import { presignR2S3Url } from "../r2/sigv4";
import {
  buildRoomMediaObjectKey,
  Env,
  HttpError,
  jsonResponse,
  parseIntEnv,
  validateMediaId,
  validateRoomCode,
  VerifiedFirebaseUser,
} from "../types";

export async function handlePlaybackUrl(
  req: Request,
  env: Env,
  user: VerifiedFirebaseUser,
  rawRoomCode: string,
  rawMediaId: string
): Promise<Response> {
  const roomCode = validateRoomCode(rawRoomCode);
  const mediaId = validateMediaId(rawMediaId);
  const room = await fetchWatchRoom(env, roomCode);
  assertMemberPlaybackAuthorization(room, user.uid, mediaId);

  const objectKey = buildRoomMediaObjectKey(roomCode, mediaId);
  const head = await env.MEDIA_BUCKET.head(objectKey);
  if (!head) {
    throw new HttpError(404, "OBJECT_NOT_FOUND", "Watch party media file is no longer available in R2.");
  }

  const urlObj = new URL(req.url);
  const purpose = urlObj.searchParams.get("purpose");
  const defaultTtlSec = parseIntEnv(env.PLAYBACK_URL_TTL_SECONDS, 1800); // 30 minutes
  const castTtlSec = parseIntEnv(env.CAST_URL_TTL_SECONDS, 14400);       // 4 hours
  let ttlSec = purpose === "cast" ? castTtlSec : defaultTtlSec;

  const nowMs = Date.now();
  const metaExpiry = Number.parseInt(head.customMetadata?.expiresAtMs || "0", 10) || 0;
  const effectiveExpiryMs = room!.r2ExpiresAtMs > 0 ? room!.r2ExpiresAtMs : metaExpiry;
  if (effectiveExpiryMs > 0) {
    const remainingSec = Math.floor((effectiveExpiryMs - nowMs) / 1000);
    if (remainingSec <= 30) {
      throw new HttpError(410, "MEDIA_EXPIRED", "Watch party media retention window has expired.");
    }
    ttlSec = Math.min(ttlSec, remainingSec);
  }

  if (
    !env.R2_ACCOUNT_ID?.trim() ||
    !env.R2_BUCKET_NAME?.trim() ||
    !env.R2_ACCESS_KEY_ID?.trim() ||
    !env.R2_SECRET_ACCESS_KEY?.trim()
  ) {
    throw new HttpError(500, "R2_CREDENTIALS_MISSING", "Worker R2 S3 signing credentials are not configured.");
  }

  const now = new Date(nowMs);
  const signedUrl = await presignR2S3Url({
    method: "GET",
    accountId: env.R2_ACCOUNT_ID,
    bucketName: env.R2_BUCKET_NAME,
    objectKey,
    accessKeyId: env.R2_ACCESS_KEY_ID,
    secretAccessKey: env.R2_SECRET_ACCESS_KEY,
    expiresInSeconds: ttlSec,
    now,
  });

  const expiresAtMs = nowMs + ttlSec * 1000;
  const renewMarginMs = Math.min(300_000, Math.floor((ttlSec * 1000) / 3));

  return jsonResponse({
    url: signedUrl,
    expiresAtMs,
    serverTimeMs: nowMs,
    renewAfterMs: expiresAtMs - renewMarginMs,
    fileSizeBytes: head.size,
    mimeType: head.httpMetadata?.contentType || "video/x-matroska",
  });
}
