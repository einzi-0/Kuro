import { verifyFirebaseIdToken } from "./auth/firebaseAuth";
import { runScheduledCleanup } from "./handlers/cleanup";
import { handlePlaybackUrl } from "./handlers/playback";
import {
  handleMediaDelete,
  handleSignParts,
  handleUploadAbort,
  handleUploadComplete,
  handleUploadInit,
} from "./handlers/uploads";
import { Env, HttpError, jsonResponse, parseIntEnv } from "./types";

const WORKER_VERSION = "1.0001";

async function routeRequest(req: Request, env: Env): Promise<Response> {
  const url = new URL(req.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";
  const method = req.method.toUpperCase();

  if (method === "GET" && path === "/v1/health") {
    return jsonResponse({
      ok: true,
      service: "kuro-r2-worker",
      version: WORKER_VERSION,
      maxUploadBytes: parseIntEnv(env.MAX_UPLOAD_BYTES, 16_106_127_360),
      defaultRetentionHours: parseIntEnv(env.DEFAULT_RETENTION_HOURS, 6),
    });
  }

  // All media/upload endpoints require verified Firebase Auth ID token
  const user = await verifyFirebaseIdToken(req.headers.get("Authorization"), env.FIREBASE_PROJECT_ID);

  // POST /v1/rooms/:roomCode/uploads/init
  const initMatch = path.match(/^\/v1\/rooms\/([^/]+)\/uploads\/init$/);
  if (method === "POST" && initMatch) {
    return handleUploadInit(req, env, user, decodeURIComponent(initMatch[1]));
  }

  // POST /v1/rooms/:roomCode/uploads/:mediaId/sign-parts
  const signMatch = path.match(/^\/v1\/rooms\/([^/]+)\/uploads\/([^/]+)\/sign-parts$/);
  if (method === "POST" && signMatch) {
    return handleSignParts(req, env, user, decodeURIComponent(signMatch[1]), decodeURIComponent(signMatch[2]));
  }

  // POST /v1/rooms/:roomCode/uploads/:mediaId/complete
  const completeMatch = path.match(/^\/v1\/rooms\/([^/]+)\/uploads\/([^/]+)\/complete$/);
  if (method === "POST" && completeMatch) {
    return handleUploadComplete(req, env, user, decodeURIComponent(completeMatch[1]), decodeURIComponent(completeMatch[2]));
  }

  // POST /v1/rooms/:roomCode/uploads/:mediaId/abort
  const abortMatch = path.match(/^\/v1\/rooms\/([^/]+)\/uploads\/([^/]+)\/abort$/);
  if (method === "POST" && abortMatch) {
    return handleUploadAbort(req, env, user, decodeURIComponent(abortMatch[1]), decodeURIComponent(abortMatch[2]));
  }

  // GET /v1/rooms/:roomCode/media/:mediaId/playback-url
  const playbackMatch = path.match(/^\/v1\/rooms\/([^/]+)\/media\/([^/]+)\/playback-url$/);
  if (method === "GET" && playbackMatch) {
    return handlePlaybackUrl(req, env, user, decodeURIComponent(playbackMatch[1]), decodeURIComponent(playbackMatch[2]));
  }

  // DELETE /v1/rooms/:roomCode/media/:mediaId
  const deleteMatch = path.match(/^\/v1\/rooms\/([^/]+)\/media\/([^/]+)$/);
  if (method === "DELETE" && deleteMatch) {
    return handleMediaDelete(env, user, decodeURIComponent(deleteMatch[1]), decodeURIComponent(deleteMatch[2]));
  }

  throw new HttpError(404, "NOT_FOUND", `Route not found: ${method} ${path}`);
}

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    try {
      return await routeRequest(req, env);
    } catch (err) {
      if (err instanceof HttpError) {
        return jsonResponse({ error: err.code, message: err.message }, err.status);
      }
      const message = err instanceof Error ? err.message : "Internal server error";
      return jsonResponse({ error: "INTERNAL_ERROR", message }, 500);
    }
  },

  async scheduled(_controller: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(runScheduledCleanup(env));
  },
};
