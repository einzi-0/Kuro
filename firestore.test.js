const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const HOST_ID = "kuro_host_0123456789ab";
const VIEWER_ID = "kuro_viewer_9876543210";
const GUEST_ID = "guest_akira_012345";
const OUTSIDER_ID = "kuro_eve_9999999999";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// --- 1. DEFAULT DENY & ROOM ENUMERATION GUARD ---

test("Unauthenticated /users reads and /rooms enumeration (list) are strictly denied", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(HOST_ID).get());
  await assertFails(db.collection("users").doc(HOST_ID).collection("libraryItems").get());
  await assertFails(db.collection("rooms").get());
  await assertFails(db.collection("rooms").where("status", "==", "ACTIVE").get());
  await assertFails(db.collection("rooms").doc("NONEXIST").get());
});

// --- 2. ACCOUNT-FREE WATCH ROOM LIFECYCLE ---

test("WatchRoom (Account-Free): create, join, playback sync, E2EE chat, voice, leave, and terminal ENDED lock", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const created = pastTime(8000);
  const roomCode = "MINT99";

  // Rejects invalid non-kuro/guest profile ID
  await assertFails(
    db.collection("rooms").doc("BADID1").set({
      hostUid: "raw_invalid_uid",
      hostName: "Bad",
      roomCode: "BADID1",
      title: "Bad Room",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "",
      mediaTitle: "",
      coverUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      lastSyncedByUid: "raw_invalid_uid",
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: ["raw_invalid_uid"],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Host creates ACTIVE room with persistent kuro_ profile ID
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).set({
      hostUid: HOST_ID,
      hostName: "@kuro_host",
      roomCode: roomCode,
      title: "Frieren Mint Friday",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "https://cdn.example.com/anime/frieren-01.mkv",
      mediaTitle: "Sousou no Frieren Ep 1",
      coverUrl: "",
      playing: true,
      positionMs: 12000,
      playbackSpeed: 1.0,
      syncVersion: 0,
      lastSyncedByUid: HOST_ID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [HOST_ID],
      mediaSourceType: "DIRECT",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Room enumeration still fails even when an ACTIVE room exists
  await assertFails(db.collection("rooms").get());

  // Viewer fetches ACTIVE room via secret room code and joins
  await assertSucceeds(db.collection("rooms").doc(roomCode).get());
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      memberUids: [HOST_ID, VIEWER_ID],
      updatedAt: pastTime(6000),
    })
  );

  // Joined viewer syncs playback state
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      playing: false,
      positionMs: 65000,
      syncVersion: 1,
      lastSyncedByUid: VIEWER_ID,
      updatedAt: pastTime(5000),
    })
  );

  // Outsider (not in memberUids) cannot sync playback or send chat
  await assertFails(
    db.collection("rooms").doc(roomCode).update({
      playing: true,
      positionMs: 99999,
      lastSyncedByUid: OUTSIDER_ID,
      updatedAt: pastTime(4500),
    })
  );
  await assertFails(
    db.collection("rooms").doc(roomCode).collection("messages").doc("msg_eve").set({
      senderUid: OUTSIDER_ID,
      senderName: "Eve",
      ciphertextB64: "abc",
      ivB64: "def",
      memberUids: [OUTSIDER_ID],
      createdAt: pastTime(4400),
    })
  );

  // Joined viewer cannot hijack mediaUrl or end the room
  await assertFails(
    db.collection("rooms").doc(roomCode).update({
      mediaUrl: "https://evil.example.com/hijack.mkv",
      lastSyncedByUid: VIEWER_ID,
      updatedAt: pastTime(4000),
    })
  );
  await assertFails(
    db.collection("rooms").doc(roomCode).update({
      status: "ENDED",
      playing: false,
      lastSyncedByUid: VIEWER_ID,
      updatedAt: pastTime(3900),
    })
  );

  // Host sends E2EE chat message
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).collection("messages").doc("msg_1").set({
      senderUid: HOST_ID,
      senderName: "@kuro_host",
      ciphertextB64: "U2FsdGVkX19jaXBoZXJ0ZXh0",
      ivB64: "MTIzNDU2Nzg5MDEy",
      memberUids: [HOST_ID, VIEWER_ID],
      createdAt: pastTime(3500),
    })
  );

  // Viewer reads messages with memberUids filter
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).collection("messages")
      .where("memberUids", "array-contains", VIEWER_ID).get()
  );

  // Voice participant presence create/update/delete
  const voiceRef = db.collection("rooms").doc(roomCode).collection("voiceParticipants").doc(VIEWER_ID);
  await assertSucceeds(
    voiceRef.set({
      userId: VIEWER_ID,
      displayName: "@kuro_viewer",
      muted: false,
      deafened: false,
      speakingLevel: 0.55,
      sdpSignal: "",
      iceCandidate: "",
      memberUids: [HOST_ID, VIEWER_ID],
      createdAt: pastTime(3000),
      updatedAt: pastTime(3000),
    })
  );
  await assertSucceeds(
    voiceRef.update({
      muted: true,
      speakingLevel: 0.0,
      updatedAt: pastTime(2500),
    })
  );
  await assertSucceeds(voiceRef.delete());

  // Non-host viewer leaves room cleanly
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      memberUids: [HOST_ID],
      updatedAt: pastTime(2000),
    })
  );

  // Host ends room -> terminal lock prevents any subsequent updates or reads
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      status: "ENDED",
      playing: false,
      lastSyncedByUid: HOST_ID,
      updatedAt: pastTime(1000),
    })
  );
  await assertFails(
    db.collection("rooms").doc(roomCode).update({
      playing: true,
      positionMs: 70000,
      lastSyncedByUid: HOST_ID,
      updatedAt: pastTime(500),
    })
  );
  await assertFails(db.collection("rooms").doc(roomCode).get());
});

// --- 3. UNIVERSAL S3/R2 PRESIGNED & LOCAL URI PROTECTION ---

test("WatchRoom S3_PRESIGNED & R2_SHARED: long presigned URLs allowed for host, content:// URIs blocked", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const created = pastTime(8000);
  const roomCode = "S3SYNC";

  // Rejects leaking local Android content:// URI
  await assertFails(
    db.collection("rooms").doc("BADURI").set({
      hostUid: HOST_ID,
      hostName: "Host",
      roomCode: "BADURI",
      title: "Bad Local Room",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "content://com.android.providers.downloads.documents/document/42",
      mediaTitle: "Local",
      coverUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      lastSyncedByUid: HOST_ID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [HOST_ID],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Create clean room
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).set({
      hostUid: HOST_ID,
      hostName: "Host",
      roomCode: roomCode,
      title: "Universal S3 Party",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "",
      mediaTitle: "",
      coverUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      syncVersion: 0,
      lastSyncedByUid: HOST_ID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [HOST_ID],
      mediaSourceType: "DIRECT",
      r2MediaId: "",
      r2Status: "NONE",
      r2FileName: "",
      r2MimeType: "",
      r2FileSizeBytes: 0,
      r2ExpiresAtMs: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Host binds S3_PRESIGNED expiring GET URL (> 250 chars)
  const presignedUrl =
    "https://acct123.r2.cloudflarestorage.com/kuro-media/watchparty/S3SYNC/ep01.mkv" +
    "?X-Amz-Algorithm=AWS4-HMAC-SHA256" +
    "&X-Amz-Credential=AKIAEXAMPLE%2F20261205%2Fauto%2Fs3%2Faws4_request" +
    "&X-Amz-Date=20261205T120000Z&X-Amz-Expires=43200&X-Amz-SignedHeaders=host" +
    "&X-Amz-Signature=" + "a".repeat(64);

  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      mediaSourceType: "S3_PRESIGNED",
      mediaUrl: presignedUrl,
      r2MediaId: "s3_direct_001",
      r2Status: "READY",
      r2FileName: "ep01.mkv",
      r2MimeType: "video/x-matroska",
      r2FileSizeBytes: 1450000000,
      r2ExpiresAtMs: Date.now() + 12 * 3600 * 1000,
      mediaTitle: "Frieren Ep 01",
      playing: false,
      positionMs: 0,
      syncVersion: 1,
      lastSyncedByUid: HOST_ID,
      updatedAt: pastTime(4000),
    })
  );
});

// --- 4. DIRECT PLAYBACK SYNC, PARTICIPANTS & HOST TRANSFER ---

test("Direct Playback Sync: fingerprint binding, participant readiness, and host transfer", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const created = pastTime(8000);
  const roomCode = "DIRSYNC";

  await assertSucceeds(
    db.collection("rooms").doc(roomCode).set({
      hostUid: HOST_ID,
      hostName: "Host",
      roomCode: roomCode,
      title: "Local Sync Night",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "",
      mediaTitle: "",
      coverUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      syncVersion: 0,
      lastSyncedByUid: HOST_ID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [HOST_ID],
      mediaSourceType: "DIRECT",
      directMediaFingerprint: "",
      directMediaSizeBytes: 0,
      directMediaDurationMs: 0,
      directMediaFormat: "",
      directMediaLabel: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Guest joins room
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      memberUids: [HOST_ID, GUEST_ID],
      updatedAt: pastTime(6000),
    })
  );

  // Host binds Direct Playback local file fingerprint
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      mediaSourceType: "LOCAL_DIRECT_SYNC",
      directMediaFingerprint: "kfp1:0123456789abcdef0123456789abcdef",
      directMediaSizeBytes: 1482000000,
      directMediaDurationMs: 1442000,
      directMediaFormat: "MKV",
      directMediaLabel: "Frieren_Ep01_1080p.mkv",
      mediaTitle: "Frieren Ep 01",
      mediaUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      syncVersion: 1,
      lastSyncedByUid: HOST_ID,
      updatedAt: pastTime(5000),
    })
  );

  // Guest publishes participant readiness doc
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).collection("participants").doc(GUEST_ID).set({
      userId: GUEST_ID,
      displayName: "Akira",
      isHost: false,
      fileFingerprint: "kfp1:0123456789abcdef0123456789abcdef",
      fileSizeBytes: 1482000000,
      fileDurationMs: 1442100,
      fileLabel: "Frieren_01_copy.mkv",
      matchStatus: "READY",
      syncStatus: "IN_SYNC",
      driftMs: 28,
      memberUids: [HOST_ID, GUEST_ID],
      createdAt: pastTime(4000),
      updatedAt: pastTime(4000),
    })
  );

  // Host transfers ownership to another member
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      hostUid: GUEST_ID,
      hostName: "Akira",
      updatedAt: pastTime(2000),
    })
  );
});

// --- 5. WATCH PARTY v2: COLLABORATIVE QUEUE, DANMAKU & NTP CLOCK PINGS ---

test("Watch Party v2: queue voting, timed Danmaku, and NTP clockPings rules enforcement", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const created = pastTime(8000);
  const roomCode = "V3SYNC";

  await assertSucceeds(
    db.collection("rooms").doc(roomCode).set({
      hostUid: HOST_ID,
      hostName: "@kuro_host",
      roomCode: roomCode,
      title: "Kuro v1.0003 Premiere",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "https://cdn.example.com/ep01.mkv",
      mediaTitle: "Ep 01",
      coverUrl: "",
      playing: true,
      positionMs: 10000,
      playbackSpeed: 1.0,
      syncVersion: 0,
      lastSyncedByUid: HOST_ID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [HOST_ID],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Viewer joins
  await assertSucceeds(
    db.collection("rooms").doc(roomCode).update({
      memberUids: [HOST_ID, VIEWER_ID],
      updatedAt: pastTime(6000),
    })
  );

  // 1. Collaborative Queue: propose, vote, reject content:// URLs & outsiders
  const qRef = db.collection("rooms").doc(roomCode).collection("queue").doc("q_ep02");
  await assertFails(
    db.collection("rooms").doc(roomCode).collection("queue").doc("q_bad").set({
      title: "Bad Local",
      mediaUrl: "content://media/external/video/99",
      coverUrl: "",
      proposedByUid: HOST_ID,
      proposedByName: "@kuro_host",
      voterUids: [HOST_ID],
      voteCount: 1,
      played: false,
      memberUids: [HOST_ID, VIEWER_ID],
      createdAt: pastTime(5000),
    })
  );
  await assertSucceeds(
    qRef.set({
      title: "Episode 02 — Next Up",
      mediaUrl: "https://cdn.example.com/ep02.mkv",
      coverUrl: "",
      proposedByUid: VIEWER_ID,
      proposedByName: "@kuro_viewer",
      voterUids: [VIEWER_ID],
      voteCount: 1,
      played: false,
      memberUids: [HOST_ID, VIEWER_ID],
      createdAt: pastTime(5000),
    })
  );
  // Host upvotes -> voteCount must equal voterUids.size()
  await assertSucceeds(
    qRef.update({
      voterUids: [VIEWER_ID, HOST_ID],
      voteCount: 2,
    })
  );
  // Tampered voteCount rejected
  await assertFails(
    qRef.update({
      voterUids: [VIEWER_ID, HOST_ID],
      voteCount: 99,
    })
  );
  await assertSucceeds(db.collection("rooms").doc(roomCode).collection("queue").get());

  // 2. Danmaku bullet comments: member can post, outsider denied, updates immutable
  const dmRef = db.collection("rooms").doc(roomCode).collection("danmaku").doc("dm_1");
  await assertSucceeds(
    dmRef.set({
      mediaKey: "ep01",
      senderUid: VIEWER_ID,
      senderName: "@kuro_viewer",
      text: "This animation is insane!!",
      timeMs: 42500,
      colorArgb: 0xFFCCFFEE,
      mode: "SCROLL",
      memberUids: [HOST_ID, VIEWER_ID],
      createdAt: pastTime(4000),
    })
  );
  await assertFails(
    db.collection("rooms").doc(roomCode).collection("danmaku").doc("dm_eve").set({
      mediaKey: "ep01",
      senderUid: OUTSIDER_ID,
      senderName: "Eve",
      text: "Intruder",
      timeMs: 42500,
      colorArgb: 0xFFFFFFFF,
      mode: "SCROLL",
      memberUids: [OUTSIDER_ID],
      createdAt: pastTime(4000),
    })
  );
  await assertFails(dmRef.update({ text: "Edited" }));
  await assertSucceeds(db.collection("rooms").doc(roomCode).collection("danmaku").get());

  // 3. NTP Clock Pings: member can echo ping, list is denied, outsider denied
  const pingRef = db.collection("rooms").doc(roomCode).collection("clockPings").doc(VIEWER_ID);
  await assertSucceeds(
    pingRef.set({
      userId: VIEWER_ID,
      seq: 1,
      pingedAt: pastTime(3000),
    })
  );
  await assertSucceeds(pingRef.get());
  await assertFails(db.collection("rooms").doc(roomCode).collection("clockPings").get());
  await assertFails(
    db.collection("rooms").doc(roomCode).collection("clockPings").doc(OUTSIDER_ID).set({
      userId: OUTSIDER_ID,
      seq: 1,
      pingedAt: pastTime(2500),
    })
  );
});

// --- 6. SHARED CROSS-PLATFORM PASSPHRASE SYNC VAULTS (/syncVaults/{vaultId}) ---

test("Passphrase Sync Vaults: list denied, SHA-256 writeProof enforced, immutable hash, subcollections & size caps", async () => {
  const crypto = require("node:crypto");
  const db = testEnv.unauthenticatedContext().firestore();

  const passphrase = "KURO-MINT-OBSD-SYNC-2026";
  const idBytes = crypto.pbkdf2Sync(passphrase, "kuro-sync-v1-id", 100000, 16, "sha256");
  const proofBytes = crypto.pbkdf2Sync(passphrase, "kuro-sync-v1-proof", 100000, 32, "sha256");
  const vaultId = "sync_" + idBytes.toString("hex");
  const writeProof = proofBytes.toString("hex");
  const writeTokenHash = crypto.createHash("sha256").update(Buffer.from(writeProof, "utf8")).digest("hex");

  const wrongProof = "0".repeat(64);
  const wrongTokenHash = crypto.createHash("sha256").update(Buffer.from(wrongProof, "utf8")).digest("hex");

  // 1. Collection enumeration (list) on /syncVaults is strictly denied
  await assertFails(db.collection("syncVaults").get());

  // 2. Invalid vaultId format rejected
  await assertFails(
    db.collection("syncVaults").doc("bad_vault_id").set({
      schemaVersion: 1,
      writeTokenHash,
      writeProof,
      updatedAtMs: Date.now(),
      lastDeviceLabel: "Pixel 9 Pro",
    })
  );

  // 3. Mismatched writeProof vs writeTokenHash rejected on create
  await assertFails(
    db.collection("syncVaults").doc(vaultId).set({
      schemaVersion: 1,
      writeTokenHash,
      writeProof: wrongProof,
      updatedAtMs: Date.now(),
      lastDeviceLabel: "Attacker",
    })
  );

  // 4. Valid vault creation succeeds
  const vaultRef = db.collection("syncVaults").doc(vaultId);
  await assertSucceeds(
    vaultRef.set({
      schemaVersion: 1,
      writeTokenHash,
      writeProof,
      updatedAtMs: Date.now(),
      lastDeviceLabel: "Pixel 9 Pro",
    })
  );

  // Enumeration still fails after vault exists
  await assertFails(db.collection("syncVaults").get());

  // Direct get with known 128-bit vaultId succeeds
  await assertSucceeds(vaultRef.get());

  // 5. Updating manifest with valid writeProof succeeds; tampering writeTokenHash or wrong proof fails
  await assertSucceeds(
    vaultRef.update({
      writeProof,
      updatedAtMs: Date.now() + 1000,
      lastDeviceLabel: "Kuro Linux Desktop",
    })
  );
  await assertFails(
    vaultRef.update({
      writeTokenHash: wrongTokenHash,
      writeProof: wrongProof,
      updatedAtMs: Date.now() + 2000,
      lastDeviceLabel: "Hijacker",
    })
  );
  await assertFails(vaultRef.delete());

  // 6. Encrypted subcollections (library, progress, bookmarks) enforce writeProof and size caps
  const libDoc = vaultRef.collection("library").doc("lib_0123456789abcdef01234567");
  await assertSucceeds(
    libDoc.set({
      schemaVersion: 1,
      writeProof,
      ciphertextB64: "U2FsdGVkX19lbmNyeXB0ZWRsaWJyYXJ5aXRlbQ==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      updatedAtMs: Date.now(),
      deleted: false,
    })
  );

  // Wrong writeProof rejected on subcollection write
  await assertFails(
    vaultRef.collection("progress").doc("prg_0123456789abcdef01234567").set({
      schemaVersion: 1,
      writeProof: wrongProof,
      ciphertextB64: "U2FsdGVkX19wcm9ncmVzcw==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      updatedAtMs: Date.now(),
      deleted: false,
    })
  );

  // Oversized ciphertext (> 16384 chars) rejected
  await assertFails(
    vaultRef.collection("bookmarks").doc("bmk_0123456789abcdef01234567").set({
      schemaVersion: 1,
      writeProof,
      ciphertextB64: "A".repeat(16385),
      ivB64: "MTIzNDU2Nzg5MDEy",
      updatedAtMs: Date.now(),
      deleted: false,
    })
  );

  // Valid progress & bookmark writes + subcollection list reads succeed
  await assertSucceeds(
    vaultRef.collection("progress").doc("prg_0123456789abcdef01234567").set({
      schemaVersion: 1,
      writeProof,
      ciphertextB64: "U2FsdGVkX19wcm9ncmVzcw==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      updatedAtMs: Date.now(),
      deleted: false,
    })
  );
  await assertSucceeds(
    vaultRef.collection("bookmarks").doc("bmk_0123456789abcdef01234567").set({
      schemaVersion: 1,
      writeProof,
      ciphertextB64: "U2FsdGVkX19ib29rbWFyaw==",
      ivB64: "MTIzNDU2Nzg5MDEy",
      updatedAtMs: Date.now(),
      deleted: false,
    })
  );
  await assertSucceeds(vaultRef.collection("library").get());
  await assertSucceeds(vaultRef.collection("progress").get());
  await assertSucceeds(vaultRef.collection("bookmarks").get());
  await assertFails(libDoc.delete());
});


