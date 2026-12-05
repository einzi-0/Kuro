const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_kuro_01";
const BOB_UID = "bob_kuro_02";
const EVE_UID = "eve_kuro_03";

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

// --- 1. UNAUTHENTICATED DENIAL ---

test("Unauthenticated users are denied across all Kuro collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("libraryItems").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(unauthDb.collection("rooms").doc("KURO42").get());
  await assertFails(unauthDb.collection("rooms").where("memberUids", "array-contains", ALICE_UID).get());
});

// --- 2. USER PROFILE ---

test("UserProfile: owner create/update succeeds; cross-user and ghost field fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      themePreset: "OBSIDIAN_VIOLET",
      audioReactiveGlow: true,
      lowEndMode: false,
      subtitleFontSizeSp: 18,
      subtitleOffsetMs: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update of theme and low-end mode succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themePreset: "CYBER_CYAN",
      lowEndMode: true,
      updatedAt: pastTime(1000),
    })
  );

  // Cross-user read & write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));

  // Ghost field & future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      subtitleFontSizeSp: 20,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

// --- 3. LIBRARY ITEMS & CLOUD PLAYLISTS ---

test("LibraryItem & Playlist: owner CRUD & list succeed; cross-user & @DocumentId id field fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime(5000);

  const itemRef = aliceDb.collection("users").doc(ALICE_UID).collection("libraryItems").doc("item_frieren_01");
  await assertSucceeds(
    itemRef.set({
      userId: ALICE_UID,
      title: "Sousou no Frieren",
      rawFilename: "[SubsPlease] Sousou no Frieren - 01 (1080p) [A1B2C3D4].mkv",
      sourceUrl: "https://r2.example.com/anime/frieren-01.mkv",
      sourceType: "CLOUDFLARE_R2",
      releaseGroup: "SubsPlease",
      resolution: "1080p",
      episodeNumber: 1,
      anilistId: 154587,
      coverUrl: "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx154587.jpg",
      bannerUrl: "",
      synopsis: "An elf mage journeys north.",
      genres: ["Adventure", "Drama", "Fantasy"],
      mediaKind: "VIDEO",
      lastPositionMs: 0,
      durationMs: 1440000,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial progress update succeeds
  await assertSucceeds(
    itemRef.update({
      lastPositionMs: 420000,
      updatedAt: pastTime(1000),
    })
  );

  // Owner list succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("libraryItems").get());

  // Cross-user list & get fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("libraryItems").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("libraryItems").doc("item_frieren_01").get());

  // Rejects extra `id` field (DocumentId collision guard)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("libraryItems").doc("item_bad").set({
      id: "item_bad",
      userId: ALICE_UID,
      title: "Bad",
      rawFilename: "bad.mkv",
      sourceUrl: "https://r2.example.com/bad.mkv",
      sourceType: "CLOUDFLARE_R2",
      releaseGroup: "",
      resolution: "1080p",
      episodeNumber: 1,
      anilistId: 0,
      coverUrl: "",
      bannerUrl: "",
      synopsis: "",
      genres: [],
      mediaKind: "VIDEO",
      lastPositionMs: 0,
      durationMs: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cloud Playlist create, update, list
  const plRef = aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_autumn");
  await assertSucceeds(
    plRef.set({
      userId: ALICE_UID,
      name: "Late Night Anime",
      description: "R2 1080p queue",
      coverUrl: "",
      itemIds: ["item_frieren_01"],
      collaborative: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    plRef.update({
      name: "Autumn Watchlist",
      itemIds: ["item_frieren_01", "item_02"],
      updatedAt: pastTime(1000),
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("playlists").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("playlists").get());
});

// --- 4. WATCH ROOMS, E2EE CHAT & VOICE PARTICIPANTS ---

test("WatchRoom: create, join via roomCode, playback sync, E2EE chat, voice presence, and terminal ENDED lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const created = pastTime(8000);
  const roomCode = "KURO99";

  // Alice creates room
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).set({
      hostUid: ALICE_UID,
      hostName: "Alice",
      roomCode: roomCode,
      title: "Frieren Friday",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "https://r2.example.com/frieren-01.mkv",
      mediaTitle: "Sousou no Frieren Ep 1",
      coverUrl: "",
      playing: true,
      positionMs: 12000,
      playbackSpeed: 1.0,
      lastSyncedByUid: ALICE_UID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [ALICE_UID],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Scoped memberUids list succeeds; unfiltered list fails
  await assertSucceeds(
    aliceDb.collection("rooms").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("rooms").get());

  // Bob joins room via roomCode (only mutates memberUids + updatedAt)
  await assertSucceeds(
    bobDb.collection("rooms").doc(roomCode).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastTime(4000),
    })
  );

  // Bob cannot hijack hostUid or salt
  await assertFails(
    bobDb.collection("rooms").doc(roomCode).update({
      hostUid: BOB_UID,
      updatedAt: pastTime(3000),
    })
  );

  // Member sync playback succeeds
  await assertSucceeds(
    bobDb.collection("rooms").doc(roomCode).update({
      playing: false,
      positionMs: 65000,
      lastSyncedByUid: BOB_UID,
      updatedAt: pastTime(2000),
    })
  );

  // Eve (non-member) cannot sync playback or send chat
  await assertFails(
    eveDb.collection("rooms").doc(roomCode).update({
      playing: false,
      positionMs: 1000,
      lastSyncedByUid: EVE_UID,
      updatedAt: pastTime(1500),
    })
  );

  // Alice sends E2EE encrypted message (ciphertext + iv + memberUids)
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).collection("messages").doc("msg_1").set({
      senderUid: ALICE_UID,
      senderName: "Alice",
      ciphertextB64: "U2FsdGVkX19jaXBoZXJ0ZXh0",
      ivB64: "MTIzNDU2Nzg5MDEy",
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: pastTime(1500),
    })
  );

  // Bob reads room messages with scoped query; Eve cannot read or write
  await assertSucceeds(
    bobDb.collection("rooms").doc(roomCode).collection("messages")
      .where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(
    eveDb.collection("rooms").doc(roomCode).collection("messages").doc("msg_1").get()
  );
  await assertFails(
    eveDb.collection("rooms").doc(roomCode).collection("messages").doc("msg_eve").set({
      senderUid: EVE_UID,
      senderName: "Eve",
      ciphertextB64: "abc",
      ivB64: "def",
      memberUids: [EVE_UID],
      createdAt: pastTime(1000),
    })
  );

  // Bob joins voice lounge & updates speaking level
  const bobVoiceRef = bobDb.collection("rooms").doc(roomCode).collection("voiceParticipants").doc(BOB_UID);
  await assertSucceeds(
    bobVoiceRef.set({
      userId: BOB_UID,
      displayName: "Bob",
      muted: false,
      deafened: false,
      speakingLevel: 0.42,
      sdpSignal: "",
      iceCandidate: "",
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: pastTime(1200),
      updatedAt: pastTime(1200),
    })
  );
  await assertSucceeds(
    bobVoiceRef.update({
      muted: true,
      speakingLevel: 0.0,
      updatedAt: pastTime(800),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).collection("voiceParticipants")
      .where("memberUids", "array-contains", ALICE_UID).get()
  );
  // Alice cannot impersonate Bob's voice doc
  await assertFails(
    aliceDb.collection("rooms").doc(roomCode).collection("voiceParticipants").doc(BOB_UID).update({
      muted: false,
      updatedAt: pastTime(500),
    })
  );

  // Host ends room -> terminal lock prevents any subsequent updates
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).update({
      status: "ENDED",
      playing: false,
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    aliceDb.collection("rooms").doc(roomCode).update({
      playing: true,
      positionMs: 70000,
      lastSyncedByUid: ALICE_UID,
      updatedAt: pastTime(200),
    })
  );
});

// --- 5. CLOUDFLARE R2 SHARED MEDIA WATCH ROOMS ---

test("WatchRoom R2 Shared Media: host-only binding, local URI rejection, and non-host hijack denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTime(8000);
  const roomCode = "R2ROOM";

  // Rejects leaking a local content:// URI in room creation
  await assertFails(
    aliceDb.collection("rooms").doc("BADURI").set({
      hostUid: ALICE_UID,
      hostName: "Alice",
      roomCode: "BADURI",
      title: "Bad Local Room",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "content://com.android.providers.downloads.documents/document/42",
      mediaTitle: "Local File",
      coverUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      lastSyncedByUid: ALICE_UID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [ALICE_UID],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Host creates clean room ready for R2 upload
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).set({
      hostUid: ALICE_UID,
      hostName: "Alice",
      roomCode: roomCode,
      title: "R2 Cinema Party",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "",
      mediaTitle: "",
      coverUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      lastSyncedByUid: ALICE_UID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [ALICE_UID],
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

  // Bob joins the room
  await assertSucceeds(
    bobDb.collection("rooms").doc(roomCode).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastTime(6000),
    })
  );

  // Host binds completed R2 shared media
  const expiresAt = Date.now() + 6 * 3600 * 1000;
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).update({
      mediaSourceType: "R2_SHARED",
      r2MediaId: "media_9f8e7d6c5b4a",
      r2Status: "READY",
      r2FileName: "Frieren_Ep01_1080p.mkv",
      r2MimeType: "video/x-matroska",
      r2FileSizeBytes: 1450000000,
      r2ExpiresAtMs: expiresAt,
      mediaUrl: "",
      mediaTitle: "Sousou no Frieren - Ep 1",
      playing: false,
      positionMs: 0,
      lastSyncedByUid: ALICE_UID,
      updatedAt: pastTime(4000),
    })
  );

  // Non-host Bob can sync playback state
  await assertSucceeds(
    bobDb.collection("rooms").doc(roomCode).update({
      playing: true,
      positionMs: 15000,
      lastSyncedByUid: BOB_UID,
      updatedAt: pastTime(3000),
    })
  );

  // Non-host Bob CANNOT hijack or alter R2 media fields
  await assertFails(
    bobDb.collection("rooms").doc(roomCode).update({
      r2MediaId: "hijacked_media_id",
      r2Status: "READY",
      lastSyncedByUid: BOB_UID,
      updatedAt: pastTime(2000),
    })
  );

  // Host ends room and marks R2 status DELETED
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).update({
      status: "ENDED",
      playing: false,
      r2Status: "DELETED",
      updatedAt: pastTime(1000),
    })
  );
});

// --- 6. GUEST WATCH PARTY JOIN BY DISPLAY NAME (NO SIGN-IN) ---

test("Guest viewer (guest_<id>) can join an ACTIVE room by invite code, sync playback, and send chat, but cannot host rooms or touch /users", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const guestDb = testEnv.unauthenticatedContext().firestore();
  const guestId = "guest_akira_012345";
  const created = pastTime(8000);
  const roomCode = "GUEST9";

  // Guest cannot create a room or access /users
  await assertFails(
    guestDb.collection("rooms").doc(roomCode).set({
      hostUid: guestId,
      hostName: "Akira",
      roomCode: roomCode,
      title: "Guest Hosted",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "",
      mediaTitle: "",
      coverUrl: "",
      playing: false,
      positionMs: 0,
      playbackSpeed: 1.0,
      lastSyncedByUid: guestId,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [guestId],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Authenticated Google host Alice creates the room
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).set({
      hostUid: ALICE_UID,
      hostName: "Alice",
      roomCode: roomCode,
      title: "Open Anime Night",
      mode: "CINEMA",
      status: "ACTIVE",
      mediaUrl: "https://r2.example.com/anime.mkv",
      mediaTitle: "Anime Ep 1",
      coverUrl: "",
      playing: true,
      positionMs: 5000,
      playbackSpeed: 1.0,
      lastSyncedByUid: ALICE_UID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [ALICE_UID],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Guest with the room code can fetch the active room and join with a valid guest_ ID
  await assertSucceeds(guestDb.collection("rooms").doc(roomCode).get());
  await assertSucceeds(
    guestDb.collection("rooms").doc(roomCode).update({
      memberUids: [ALICE_UID, guestId],
      updatedAt: pastTime(4000),
    })
  );

  // Joined guest can sync playback state
  await assertSucceeds(
    guestDb.collection("rooms").doc(roomCode).update({
      playing: false,
      positionMs: 18000,
      lastSyncedByUid: guestId,
      updatedAt: pastTime(3000),
    })
  );

  // Joined guest CANNOT change mediaUrl or R2 fields
  await assertFails(
    guestDb.collection("rooms").doc(roomCode).update({
      mediaUrl: "https://evil.example.com/hijack.mkv",
      lastSyncedByUid: guestId,
      updatedAt: pastTime(2000),
    })
  );

  // Joined guest can send E2EE chat message with their chosen display name
  await assertSucceeds(
    guestDb.collection("rooms").doc(roomCode).collection("messages").doc("msg_guest_1").set({
      senderUid: guestId,
      senderName: "Akira",
      ciphertextB64: "U2FsdGVkX19jaXBoZXJ0ZXh0",
      ivB64: "MTIzNDU2Nzg5MDEy",
      memberUids: [ALICE_UID, guestId],
      createdAt: pastTime(1500),
    })
  );
});

// --- 7. DIRECT PLAYBACK SYNCHRONISATION & HOST TRANSFER ---

test("Direct Playback Sync: host-only fingerprint binding, participant readiness CRUD, impersonation denial, and safe host transfer", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const guestDb = testEnv.unauthenticatedContext().firestore();
  const guestId = "guest_yuki_987654";
  const created = pastTime(8000);
  const roomCode = "DIRSYNC";

  // Host creates room
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).set({
      hostUid: ALICE_UID,
      hostName: "Alice",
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
      lastSyncedByUid: ALICE_UID,
      e2eeSaltB64: "c2FsdDEyMzQ1Njc4OTAxMg==",
      memberUids: [ALICE_UID],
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

  // Bob and Guest join
  await assertSucceeds(
    bobDb.collection("rooms").doc(roomCode).update({
      memberUids: [ALICE_UID, BOB_UID],
      updatedAt: pastTime(6000),
    })
  );
  await assertSucceeds(
    guestDb.collection("rooms").doc(roomCode).update({
      memberUids: [ALICE_UID, BOB_UID, guestId],
      updatedAt: pastTime(5500),
    })
  );

  // Host binds Direct Playback local file fingerprint
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).update({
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
      lastSyncedByUid: ALICE_UID,
      updatedAt: pastTime(5000),
    })
  );

  // Non-host Bob & Guest CANNOT hijack Direct Playback target fingerprint
  await assertFails(
    bobDb.collection("rooms").doc(roomCode).update({
      directMediaFingerprint: "kfp1:deadbeef",
      lastSyncedByUid: BOB_UID,
      updatedAt: pastTime(4500),
    })
  );
  await assertFails(
    guestDb.collection("rooms").doc(roomCode).update({
      directMediaFingerprint: "kfp1:deadbeef",
      lastSyncedByUid: guestId,
      updatedAt: pastTime(4500),
    })
  );

  // Participants (Bob & Guest) publish their own readiness docs
  const bobPartRef = bobDb.collection("rooms").doc(roomCode).collection("participants").doc(BOB_UID);
  await assertSucceeds(
    bobPartRef.set({
      userId: BOB_UID,
      displayName: "Bob",
      isHost: false,
      fileFingerprint: "kfp1:0123456789abcdef0123456789abcdef",
      fileSizeBytes: 1482000000,
      fileDurationMs: 1442100,
      fileLabel: "Frieren_01_copy.mkv",
      matchStatus: "READY",
      syncStatus: "IN_SYNC",
      driftMs: 42,
      memberUids: [ALICE_UID, BOB_UID, guestId],
      createdAt: pastTime(4000),
      updatedAt: pastTime(4000),
    })
  );
  await assertSucceeds(
    guestDb.collection("rooms").doc(roomCode).collection("participants").doc(guestId).set({
      userId: guestId,
      displayName: "Yuki",
      isHost: false,
      fileFingerprint: "",
      fileSizeBytes: 0,
      fileDurationMs: 0,
      fileLabel: "",
      matchStatus: "NONE",
      syncStatus: "WAITING_FOR_MEDIA",
      driftMs: 0,
      memberUids: [ALICE_UID, BOB_UID, guestId],
      createdAt: pastTime(3800),
      updatedAt: pastTime(3800),
    })
  );

  // Bob cannot overwrite Alice's participant readiness doc
  await assertFails(
    bobDb.collection("rooms").doc(roomCode).collection("participants").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Spoofed",
      isHost: true,
      fileFingerprint: "",
      fileSizeBytes: 0,
      fileDurationMs: 0,
      fileLabel: "",
      matchStatus: "MISMATCH",
      syncStatus: "IDLE",
      driftMs: 0,
      memberUids: [ALICE_UID, BOB_UID, guestId],
      createdAt: pastTime(3500),
      updatedAt: pastTime(3500),
    })
  );

  // Host cannot transfer ownership to a guest_ viewer
  await assertFails(
    aliceDb.collection("rooms").doc(roomCode).update({
      hostUid: guestId,
      hostName: "Yuki",
      updatedAt: pastTime(3000),
    })
  );

  // Host transfers ownership to signed-in member Bob
  await assertSucceeds(
    aliceDb.collection("rooms").doc(roomCode).update({
      hostUid: BOB_UID,
      hostName: "Bob",
      updatedAt: pastTime(2500),
    })
  );
});



