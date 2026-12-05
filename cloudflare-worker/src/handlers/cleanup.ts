import { fetchWatchRoom } from "../auth/firestoreAuthz";
import { Env } from "../types";

const MAX_OBJECTS_PER_SWEEP = 100;

export interface CleanupSummary {
  scanned: number;
  deleted: number;
}

/**
 * Scheduled hourly Worker Cron cleanup for sub-24h retention enforcement.
 * Complements the 1-day R2 Bucket Lifecycle rule safety net.
 */
export async function runScheduledCleanup(env: Env): Promise<CleanupSummary> {
  const nowMs = Date.now();
  const listed = await env.MEDIA_BUCKET.list({
    prefix: "rooms/",
    limit: MAX_OBJECTS_PER_SWEEP,
    include: ["customMetadata"],
  } as R2ListOptions);

  const roomStatusCache = new Map<string, string | null>();
  let deleted = 0;

  for (const obj of listed.objects) {
    const meta = obj.customMetadata || {};
    const expiresAtMs = Number.parseInt(meta.expiresAtMs || "0", 10) || 0;
    let shouldDelete = expiresAtMs > 0 && nowMs >= expiresAtMs;

    if (!shouldDelete) {
      const roomCode = meta.roomCode || obj.key.split("/")[1] || "";
      if (roomCode) {
        let status = roomStatusCache.get(roomCode);
        if (status === undefined) {
          try {
            const room = await fetchWatchRoom(env, roomCode);
            status = room ? room.status : null;
          } catch {
            status = "UNKNOWN";
          }
          roomStatusCache.set(roomCode, status);
        }
        if (status === null || status === "ENDED") {
          shouldDelete = true;
        }
      }
    }

    if (shouldDelete) {
      await env.MEDIA_BUCKET.delete(obj.key);
      deleted++;
    }
  }

  return { scanned: listed.objects.length, deleted };
}
