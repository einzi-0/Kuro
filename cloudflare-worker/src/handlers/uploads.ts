import { assertHostAuthorization, fetchWatchRoom } from "../auth/firestoreAuthz";
import { computeR2MultipartLayout, MAX_R2_PARTS, presignR2S3Url } from "../r2/sigv4";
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

const MAX_PARTS_PER_SIGN_BATCH = 25;
const ALLOWED_EXTENSIONS = new Set([
  ".mkv",
  ".mp4",
  ".m4v",
  ".webm",
  ".mov",
  ".ts",
  ".avi",
  ".flac",
  ".mp3",
  ".opus",
  ".ogg",
  ".m4a",
  ".wav",
]);

function sanitizeFileName(raw: string): string {
  const base = raw.split(/[\\/]/).pop() || "watchparty_video.mkv";
  return base.replace(/[^\w.\-\s()[\]]+/g, "_").trim().slice(0, 200) || "watchparty_video.mkv";
}

function validateFileExtensionAndMime(fileName: string, mimeType: string): string {
  const lower = fileName.toLowerCase();
  const dotIdx = lower.lastIndexOf(".");
  const ext = dotIdx >= 0 ? lower.slice(dotIdx) : "";
  const cleanMime = mimeType.trim().toLowerCase().slice(0, 80);

  const mimeAllowed =
    cleanMime.startsWith("video/") ||
    cleanMime.startsWith("audio/") ||
    cleanMime === "application/octet-stream" ||
    cleanMime === "application/x-matroska" ||
    cleanMime === "";

  if (!mimeAllowed && !ALLOWED_EXTENSIONS.has(ext)) {
    throw new HttpError(400, "UNSUPPORTED_MEDIA_TYPE", "Only video and audio media files are supported.");
  }

  if (cleanMime && cleanMime !== "application/octet-stream") {
    return cleanMime;
  }
  switch (ext) {
    case ".mkv":
      return "video/x-matroska";
    case ".mp4":
    case ".m4v":
      return "video/mp4";
    case ".webm":
      return "video/webm";
    case ".mov":
      return "video/quicktime";
    case ".flac":
      return "audio/flac";
    case ".mp3":
      return "audio/mpeg";
    case ".opus":
    case ".ogg":
      return "audio/ogg";
    default:
      return "application/octet-stream";
  }
}

function assertR2CredentialsConfigured(env: Env): void {
  if (
    !env.R2_ACCOUNT_ID?.trim() ||
    !env.R2_BUCKET_NAME?.trim() ||
    !env.R2_ACCESS_KEY_ID?.trim() ||
    !env.R2_SECRET_ACCESS_KEY?.trim()
  ) {
    throw new HttpError(
      500,
      "R2_CREDENTIALS_MISSING",
      "Worker R2 S3 credentials (R2_ACCOUNT_ID, R2_BUCKET_NAME, R2_ACCESS_KEY_ID, R2_SECRET_ACCESS_KEY) are not configured."
    );
  }
}

async function signPartBatch(
  env: Env,
  objectKey: string,
  uploadId: string,
  partNumbers: number[]
): Promise<Array<{ partNumber: number; url: string; expiresAtMs: number }>> {
  assertR2CredentialsConfigured(env);
  const partTtlSec = parseIntEnv(env.PART_URL_TTL_SECONDS, 900);
  const now = new Date();
  const expiresAtMs = now.getTime() + partTtlSec * 1000;

  return Promise.all(
    partNumbers.map(async (partNumber) => {
      const url = await presignR2S3Url({
        method: "PUT",
        accountId: env.R2_ACCOUNT_ID,
        bucketName: env.R2_BUCKET_NAME,
        objectKey,
        accessKeyId: env.R2_ACCESS_KEY_ID,
        secretAccessKey: env.R2_SECRET_ACCESS_KEY,
        expiresInSeconds: partTtlSec,
        queryParams: {
          partNumber: String(partNumber),
          uploadId,
        },
        now,
      });
      return { partNumber, url, expiresAtMs };
    })
  );
}

export async function handleUploadInit(
  req: Request,
  env: Env,
  user: VerifiedFirebaseUser,
  rawRoomCode: string
): Promise<Response> {
  const roomCode = validateRoomCode(rawRoomCode);
  const room = await fetchWatchRoom(env, roomCode);
  assertHostAuthorization(room, user.uid, false);

  const body = (await req.json().catch(() => null)) as {
    fileName?: string;
    mimeType?: string;
    fileSizeBytes?: number;
    retentionHours?: number;
  } | null;

  if (!body || typeof body.fileSizeBytes !== "number" || !Number.isFinite(body.fileSizeBytes) || body.fileSizeBytes <= 0) {
    throw new HttpError(400, "INVALID_FILE_SIZE", "A valid positive fileSizeBytes is required.");
  }

  const maxBytes = parseIntEnv(env.MAX_UPLOAD_BYTES, 16_106_127_360); // 15 GiB
  if (body.fileSizeBytes > maxBytes) {
    throw new HttpError(413, "FILE_TOO_LARGE", `File exceeds maximum allowed upload size (${maxBytes} bytes).`);
  }

  const safeFileName = sanitizeFileName(body.fileName || "media.mkv");
  const resolvedMime = validateFileExtensionAndMime(safeFileName, body.mimeType || "");
  const layout = computeR2MultipartLayout(body.fileSizeBytes);

  const defaultRetentionHrs = parseIntEnv(env.DEFAULT_RETENTION_HOURS, 6);
  const retentionHours = Math.max(1, Math.min(body.retentionHours ?? defaultRetentionHrs, 24));
  const nowMs = Date.now();
  const expiresAtMs = nowMs + retentionHours * 3600 * 1000;

  assertR2CredentialsConfigured(env);
  const mediaId = `m_${crypto.randomUUID().replace(/-/g, "").slice(0, 20)}`;
  const objectKey = buildRoomMediaObjectKey(roomCode, mediaId);

  const multipart = await env.MEDIA_BUCKET.createMultipartUpload(objectKey, {
    httpMetadata: {
      contentType: resolvedMime,
      contentDisposition: `inline; filename="${safeFileName.replace(/"/g, "")}"`,
    },
    customMetadata: {
      roomCode,
      mediaId,
      hostUid: user.uid,
      fileName: safeFileName,
      expiresAtMs: String(expiresAtMs),
      createdAtMs: String(nowMs),
    },
  });

  const initialCount = Math.min(layout.totalParts, 20);
  const initialPartNumbers = Array.from({ length: initialCount }, (_, idx) => idx + 1);
  const initialParts = await signPartBatch(env, objectKey, multipart.uploadId, initialPartNumbers);

  return jsonResponse({
    mediaId,
    uploadId: multipart.uploadId,
    partSizeBytes: layout.partSizeBytes,
    totalParts: layout.totalParts,
    fileName: safeFileName,
    mimeType: resolvedMime,
    expiresAtMs,
    initialParts,
  });
}

export async function handleSignParts(
  req: Request,
  env: Env,
  user: VerifiedFirebaseUser,
  rawRoomCode: string,
  rawMediaId: string
): Promise<Response> {
  const roomCode = validateRoomCode(rawRoomCode);
  const mediaId = validateMediaId(rawMediaId);
  const room = await fetchWatchRoom(env, roomCode);
  assertHostAuthorization(room, user.uid, false);

  const body = (await req.json().catch(() => null)) as {
    uploadId?: string;
    partNumbers?: number[];
  } | null;

  if (!body || !body.uploadId || !Array.isArray(body.partNumbers) || body.partNumbers.length === 0) {
    throw new HttpError(400, "INVALID_SIGN_REQUEST", "uploadId and non-empty partNumbers array are required.");
  }
  if (body.partNumbers.length > MAX_PARTS_PER_SIGN_BATCH) {
    throw new HttpError(400, "BATCH_TOO_LARGE", `At most ${MAX_PARTS_PER_SIGN_BATCH} parts may be signed per request.`);
  }

  const sanitizedParts = Array.from(new Set(body.partNumbers)).map((n) => {
    if (!Number.isInteger(n) || n < 1 || n > MAX_R2_PARTS) {
      throw new HttpError(400, "INVALID_PART_NUMBER", `Part number out of bounds: ${n}`);
    }
    return n;
  });

  const objectKey = buildRoomMediaObjectKey(roomCode, mediaId);
  const parts = await signPartBatch(env, objectKey, body.uploadId.trim(), sanitizedParts);
  return jsonResponse({ mediaId, parts });
}

export async function handleUploadComplete(
  req: Request,
  env: Env,
  user: VerifiedFirebaseUser,
  rawRoomCode: string,
  rawMediaId: string
): Promise<Response> {
  const roomCode = validateRoomCode(rawRoomCode);
  const mediaId = validateMediaId(rawMediaId);
  const room = await fetchWatchRoom(env, roomCode);
  assertHostAuthorization(room, user.uid, false);

  const body = (await req.json().catch(() => null)) as {
    uploadId?: string;
    parts?: Array<{ partNumber: number; eTag: string }>;
  } | null;

  if (!body || !body.uploadId || !Array.isArray(body.parts) || body.parts.length === 0) {
    throw new HttpError(400, "INVALID_COMPLETE_REQUEST", "uploadId and completed parts list are required.");
  }

  const objectKey = buildRoomMediaObjectKey(roomCode, mediaId);
  const normalizedParts: R2UploadedPart[] = body.parts
    .map((p) => ({
      partNumber: Number(p.partNumber),
      etag: String(p.eTag || "").replace(/^"|"$/g, "").trim(),
    }))
    .sort((a, b) => a.partNumber - b.partNumber);

  for (const p of normalizedParts) {
    if (!Number.isInteger(p.partNumber) || p.partNumber < 1 || !p.etag) {
      throw new HttpError(400, "INVALID_PART_ETAG", "Every completed part requires a valid partNumber and eTag.");
    }
  }

  try {
    const uploadHandle = env.MEDIA_BUCKET.resumeMultipartUpload(objectKey, body.uploadId.trim());
    await uploadHandle.complete(normalizedParts);
  } catch (err) {
    // Idempotency check: if already completed by a retried request, verify via HEAD
    const existingObj = await env.MEDIA_BUCKET.head(objectKey);
    if (!existingObj) {
      const msg = err instanceof Error ? err.message : "Failed to complete R2 multipart upload.";
      throw new HttpError(409, "COMPLETE_FAILED", msg);
    }
  }

  const head = await env.MEDIA_BUCKET.head(objectKey);
  if (!head || head.size <= 0) {
    throw new HttpError(500, "OBJECT_VERIFICATION_FAILED", "Completed R2 object could not be verified.");
  }

  const meta = head.customMetadata || {};
  const expiresAtMs = Number.parseInt(meta.expiresAtMs || "0", 10) ||
    Date.now() + parseIntEnv(env.DEFAULT_RETENTION_HOURS, 6) * 3600 * 1000;

  return jsonResponse({
    mediaId,
    status: "READY",
    fileName: meta.fileName || "media.mkv",
    mimeType: head.httpMetadata?.contentType || "video/x-matroska",
    fileSizeBytes: head.size,
    expiresAtMs,
  });
}

export async function handleUploadAbort(
  req: Request,
  env: Env,
  user: VerifiedFirebaseUser,
  rawRoomCode: string,
  rawMediaId: string
): Promise<Response> {
  const roomCode = validateRoomCode(rawRoomCode);
  const mediaId = validateMediaId(rawMediaId);
  const room = await fetchWatchRoom(env, roomCode);
  assertHostAuthorization(room, user.uid, true);

  const body = (await req.json().catch(() => null)) as { uploadId?: string } | null;
  if (!body?.uploadId) {
    throw new HttpError(400, "MISSING_UPLOAD_ID", "uploadId is required to abort multipart upload.");
  }

  const objectKey = buildRoomMediaObjectKey(roomCode, mediaId);
  try {
    await env.MEDIA_BUCKET.resumeMultipartUpload(objectKey, body.uploadId.trim()).abort();
  } catch {
    // Abort is best-effort/idempotent if already aborted or expired
  }

  return jsonResponse({ aborted: true, mediaId });
}

export async function handleMediaDelete(
  env: Env,
  user: VerifiedFirebaseUser,
  rawRoomCode: string,
  rawMediaId: string
): Promise<Response> {
  const roomCode = validateRoomCode(rawRoomCode);
  const mediaId = validateMediaId(rawMediaId);
  const room = await fetchWatchRoom(env, roomCode);
  assertHostAuthorization(room, user.uid, true);

  const objectKey = buildRoomMediaObjectKey(roomCode, mediaId);
  await env.MEDIA_BUCKET.delete(objectKey);
  return jsonResponse({ deleted: true, mediaId });
}
