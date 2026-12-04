import { describe, expect, it } from "vitest";
import { assertHostAuthorization, assertMemberPlaybackAuthorization } from "../src/auth/firestoreAuthz";
import { computeR2MultipartLayout, DEFAULT_R2_PART_SIZE, presignR2S3Url } from "../src/r2/sigv4";
import { buildRoomMediaObjectKey, FirestoreWatchRoom, HttpError } from "../src/types";

describe("Cloudflare R2 Multipart Layout", () => {
  it("uses 8 MiB uniform parts for standard video files", () => {
    const layout = computeR2MultipartLayout(50 * 1024 * 1024); // 50 MiB
    expect(layout.partSizeBytes).toBe(DEFAULT_R2_PART_SIZE);
    expect(layout.totalParts).toBe(7); // 6 x 8 MiB + 1 x 2 MiB final part
  });

  it("handles small files below 5 MiB as a single final part", () => {
    const layout = computeR2MultipartLayout(1_024_000);
    expect(layout.totalParts).toBe(1);
    expect(layout.partSizeBytes).toBe(DEFAULT_R2_PART_SIZE);
  });

  it("scales uniform part size upward when file exceeds 10,000 x 8 MiB", () => {
    const hundredGiB = 100 * 1024 * 1024 * 1024;
    const layout = computeR2MultipartLayout(hundredGiB);
    expect(layout.totalParts).toBeLessThanOrEqual(10_000);
    expect(layout.partSizeBytes).toBeGreaterThan(DEFAULT_R2_PART_SIZE);
  });
});

describe("AWS SigV4 R2 S3 Presigning", () => {
  it("generates a deterministic presigned GET URL on the R2 S3 API endpoint", async () => {
    const url = await presignR2S3Url({
      method: "GET",
      accountId: "abc123account",
      bucketName: "kuro-watchparty-media",
      objectKey: "rooms/KURO99/m_1234567890abcdef",
      accessKeyId: "AKIAEXAMPLEKEY",
      secretAccessKey: "SECRETEXAMPLEKEY",
      expiresInSeconds: 1800,
      now: new Date("2026-01-15T12:00:00.000Z"),
    });

    const parsed = new URL(url);
    expect(parsed.origin).toBe("https://abc123account.r2.cloudflarestorage.com");
    expect(parsed.pathname).toBe("/kuro-watchparty-media/rooms/KURO99/m_1234567890abcdef");
    expect(parsed.searchParams.get("X-Amz-Algorithm")).toBe("AWS4-HMAC-SHA256");
    expect(parsed.searchParams.get("X-Amz-SignedHeaders")).toBe("host");
    expect(parsed.searchParams.get("X-Amz-Expires")).toBe("1800");
    expect(parsed.searchParams.get("X-Amz-Signature")).toMatch(/^[0-9a-f]{64}$/);
  });

  it("includes uploadId and partNumber query parameters for multipart PUT signing", async () => {
    const url = await presignR2S3Url({
      method: "PUT",
      accountId: "abc123account",
      bucketName: "kuro-watchparty-media",
      objectKey: "rooms/KURO99/m_1234567890abcdef",
      accessKeyId: "AKIAEXAMPLEKEY",
      secretAccessKey: "SECRETEXAMPLEKEY",
      expiresInSeconds: 900,
      queryParams: { partNumber: "3", uploadId: "upload_xyz" },
      now: new Date("2026-01-15T12:00:00.000Z"),
    });

    const parsed = new URL(url);
    expect(parsed.searchParams.get("partNumber")).toBe("3");
    expect(parsed.searchParams.get("uploadId")).toBe("upload_xyz");
    expect(parsed.searchParams.get("X-Amz-Signature")).toMatch(/^[0-9a-f]{64}$/);
  });
});

describe("WatchRoom Authorization & Key Scoping", () => {
  const activeRoom: FirestoreWatchRoom = {
    roomCode: "KURO99",
    hostUid: "host_uid_1",
    status: "ACTIVE",
    memberUids: ["host_uid_1", "viewer_uid_2"],
    mediaSourceType: "R2_SHARED",
    r2MediaId: "m_9988776655",
    r2Status: "READY",
    r2ExpiresAtMs: Date.now() + 3600_000,
  };

  it("permits host and denies non-host for upload management", () => {
    expect(assertHostAuthorization(activeRoom, "host_uid_1")).toBe(activeRoom);
    expect(() => assertHostAuthorization(activeRoom, "viewer_uid_2")).toThrow(HttpError);
  });

  it("permits active member and denies outsiders or expired media for playback", () => {
    expect(assertMemberPlaybackAuthorization(activeRoom, "viewer_uid_2", "m_9988776655")).toBe(activeRoom);
    expect(() => assertMemberPlaybackAuthorization(activeRoom, "outsider_3", "m_9988776655")).toThrow(HttpError);
    expect(() =>
      assertMemberPlaybackAuthorization({ ...activeRoom, r2ExpiresAtMs: Date.now() - 1000 }, "viewer_uid_2", "m_9988776655")
    ).toThrow(HttpError);
  });

  it("rejects path traversal in object key derivation", () => {
    expect(buildRoomMediaObjectKey("kuro99", "m_12345678")).toBe("rooms/KURO99/m_12345678");
    expect(() => buildRoomMediaObjectKey("../etc", "m_12345678")).toThrow(HttpError);
  });
});
