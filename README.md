# Kuro — Mint Obsidian Media Player & Watch Party Studio (v1.0003)

**Kuro** is an account-free, local-first Android media player, universal multi-cloud S3 browser, spatial ASS subtitle engine, and encrypted Watch Party theater built with **Jetpack Compose**, **Material Design 3**, and **AndroidX Media3**.

Designed natively for **120Hz OLED** (`Mint Obsidian`, `#CCFFEE`) and **Non-OLED LCD** (`Mint Slate`) displays with zero account lock-in.

---

## Core Capabilities (v1.0003)

### 1. Native 120Hz Mint Obsidian & Mint Slate UI + Gestures
- **Mint Obsidian (`#CCFFEE`)** default OLED dark theme alongside **Mint Slate (Non-OLED LCD)**, **Mint Daylight**, and 5 studio themes.
- **Zero-jank 120Hz architecture**: GPU draw-phase audio glow, spring-driven `AnimatedContent` tab & root transitions, tactile `kuroBounceClick` feedback.
- **App-Wide Gestures**:
  - Swipe horizontally across the bottom navigation dock to glide between tabs.
  - Swipe left/right (or tap `×`) on the floating Mini-Player Pill to dismiss it cleanly; swipe up to expand theater.
  - Pull-to-refresh on Library & Updates to scan connected cloud buckets.
  - Swipe episodes right in Series Detail to toggle watched, or swipe left to queue into the encrypted offline Vault.
  - Pinch-to-zoom inside the video player to switch Fit ↔ Crop, swipe down in portrait to minimize, double-tap edges to seek, hold to play at 2x speed, and drag left/right edges for brightness & volume.

### 2. Universal Multi-Cloud Storage Engine + Parallel Resumable S3 Uploads
- Full in-app credential management (encrypted via Android Keystore) for **Cloudflare R2**, **AWS S3**, **DigitalOcean Spaces**, **Backblaze B2**, **Wasabi**, **MinIO / Custom S3**, **Cloudflare Workers**, and **WebDAV / Direct HTTP**.
- **On-Device AWS Signature V4** signing with expiring presigned playback URLs and optional custom CDN domain support — secret keys never leave your device.
- **3-Way Parallel Resumable Multipart Uploads** with Room checkpoints (`Pause` & `Resume` even after interruptions).
- **Recursive Cloud Bucket Auto-Indexer** (`WorkManager` 6-hour periodic + on-demand pull-to-refresh) populating the Library **Updates** feed with 1-tap *Import & Play*.

### 3. Spatial ASS Subtitle & Typesetting Engine
- Full **ASS / SSA**, **SRT**, and **WebVTT** rendering with exact PlayRes coordinate scaling so board signs (`\pos`, `\an`, `\move`, `\org`, `\frz`) sit precisely above in-scene signs without crowding bottom dialogue.
- Full support for **vector drawings (`\p1..4`)**, **animated transforms (`\t`)**, **fades (`\fad`/`\fade`)**, **karaoke timing (`\k`/`\kf`/`\ko`/`\K`)**, and **clipping regions (`\clip`/`\iclip`)**.
- Three override modes (*Respect ASS Typesetting*, *Keep Layout & Override Font*, *Override All Styles*), custom typography, border width/color, shadow depth, margins, sync offset, and Dual Subtitles.

### 4. MKV Chapters, AniSkip & Live Scrub Filmstrip
- Native **EBML / Matroska (`MKV`)** chapter parser working on both local SAF files and remote HTTP Range streams, with **AniSkip v2** fallback via AniList → MAL ID resolution.
- Segmented chapter highlight track inside the player scrubber, live hover **Scrub Filmstrip** frame preview, and configurable **Auto-Skip OP / ED / Recap** with a 3-second cancelable countdown pill.

### 5. Zero-Cloud Wi-Fi LAN Theater & NSD Discovery
- Built-in **HTTP/1.1 Byte-Range streaming server** (`KuroLanHttpServer`) serving local SAF files over Wi-Fi with zero cloud upload, paired with an embedded **Mint Obsidian Web Companion** HTML5 player for laptops/TVs.
- Automatic local network room discovery via Android **NSD (`_kurostream._tcp.`)** and local-file-to-Chromecast/DLNA bridge.

### 6. Watch Party v2 (Zero Sign-In, E2EE & Sub-50ms Sync)
- Local device identity & editable **Profile** (`@username`, display name, bio, avatar, watch analytics, AES-256 `.kurobackup` export/restore) — **no Google Sign-In required**.
- **5-sample RTT NTP Clock Calibration** for tight cross-device drift compensation.
- **Collaborative Episode Voting Queue** where every viewer proposes cloud/HTTP streams and upvotes what plays next.
- **120fps Danmaku Timed Bullet Comments** (Scroll / Top / Bottom lanes) with live color, opacity, and speed controls.
- AES-256-GCM **E2EE party chat**, floating emoji reactions, voice room signaling, QR/code invites, and local-file fingerprint matching.

### 7. Seekable Chunked AES-256-GCM Offline Vault (`KRV2`)
- **256 KiB chunked AES-256-GCM** encrypted storage (`KRV2` binary format) enabling **O(1) instant random-access seeking** on multi-gigabyte offline files without decrypting from byte 0.
- Background **WorkManager** download queue with a **Wi-Fi-only** toggle.

### 8. Background Playback, PiP, Video LUTs, Lyrics & Pro Audio DSP
- **Media3 `MediaSessionService`** for lockscreen/notification transport controls and smooth background audio playback.
- Interactive **Picture-in-Picture (`RemoteAction`)** controls (Rewind 10s, Play/Pause, Forward 10s).
- **Cinematic Video LUTs** (*Original*, *Anime Vivid*, *OLED Cinema*, *Studio Rec.709*, *Manga Noir*, *Warm Night*) powered by GPU `ColorMatrix` / AGSL grading.
- Synchronized **`.lrc` / Enhanced Word-Level Lyrics** engine with click-to-seek lines.
- **Pro Hardware Audio DSP**: 5-band Equalizer, `BassBoost`, `Virtualizer`, API 28+ `DynamicsProcessing` Night Compressor & Loudness Normalizer, plus Night Volume Boost.

---

## Project Structure

- `app/src/main/java/com/example/MainActivity.kt` — Edge-to-edge Compose host, 120Hz display mode, auto-rotation, PiP actions, directional transitions.
- `app/src/main/java/com/example/viewmodel/KuroViewModel.kt` — Central reactive state & coordinator across all 8 engines.
- `app/src/main/java/com/example/player/` — Media3 controller, `KuroMediaSessionService`, `MkvChapterParser`, `AniSkipClient`, `FilmstripGenerator`, `VideoGradingEngine`, `LrcLyricsEngine`, `SubtitleEngine`, `SubtitleOverlay`, `DanmakuOverlay`.
- `app/src/main/java/com/example/data/` — Room v4 database (`KuroDatabase`), `KuroPreferences`, `KuroCrypto` (`KRV2`), `VaultRepository`, `VaultDownloadWorker`, `S3SigV4Signer`, `UniversalS3Client`, `CloudAutoIndexer`, `KuroFirestoreRepository`, `NtpClockCalibrator`, `WatchPartySyncEngine`.
- `app/src/main/java/com/example/network/` — `KuroLanHttpServer`, `LanNsdDiscoveryManager`, `AniListApi`, `R2WatchPartyUploadClient`.
- `app/src/main/java/com/example/ui/` — Mint Obsidian / Mint Slate themes, `ObsidianGlass`, `SetupWizardScreen`, `LibraryScreen`, `SeriesDetailScreen`, `PlayerScreen`, `PlayerInspectorPanels`, `WatchPartyScreen`, `VaultPlaylistsScreen`, `SettingsScreen`, `ProfileScreen`.
- `cloudflare-worker/` — Optional Cloudflare Worker proxy for R2 multipart uploads.
- `firestore.rules` & `firestore.test.js` — Zero-trust Firestore security rules and automated emulator tests.

---

## Building & Testing

```bash
# Build debug APK
gradle :app:assembleDebug

# Run JVM & Robolectric regression suite
gradle :app:testDebugUnitTest

# Run Firestore Security Rules emulator test suite
firebase emulators:exec --only firestore --project demo-no-project "node --test firestore.test.js"
```
