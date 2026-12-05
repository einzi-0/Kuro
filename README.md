# Kuro — v1.0002

**Kuro** is a 120Hz-native Android media player, series library organizer, universal cloud streamer, and zero-account social Watch Party studio built with **Kotlin**, **Jetpack Compose (Material 3)**, **Media3 / ExoPlayer**, and **Room**.

---

## Highlights in v1.0002

### Zero-Account Local Profile & First-Launch Setup Wizard
- **No Google Sign-In or Mandatory Cloud Accounts**: All personal library entries, playlists, categories, bookmarks, watch analytics, and encrypted cloud storage keys stay strictly on-device in **Room** + **DataStore** + **Android Keystore**.
- **Editable Profile Page**: Set your `@username`, display name, bio, custom Photo Picker avatar or Mint Obsidian avatar preset, track total watch time, completed episodes, and daily streak, switch OLED / Non-OLED themes with one tap, and export/restore **AES-256-GCM passphrase-encrypted backups** (`.kurobak`).
- **Interactive Setup Wizard**: Launches on first run (and re-runnable anytime from Profile or Studio) with live OLED / Non-OLED theme morphing, `@username` identity setup, optional Universal Cloud Storage setup + live Connection Test, and Theater/Subtitle preview.

### Universal In-App Cloud Storage (Zero Wrangler Friction)
Configure and switch between unlimited cloud storage profiles directly inside **Studio -> Cloud** — no CLI or Wrangler secrets required:
- **Cloudflare R2** (`region: auto`, path-style)
- **Amazon AWS S3** (virtual-hosted or path-style)
- **DigitalOcean Spaces**
- **Backblaze B2**
- **Wasabi Cloud**
- **MinIO / Self-Hosted S3** (HTTPS, plus local LAN HTTP for `localhost` / `192.168.x.x` / `10.x.x.x`)
- **Optional Cloudflare Worker** (`kuro-r2-worker`) & **WebDAV / Direct HTTP**

All S3 signing (`AWS4-HMAC-SHA256`) runs **100% on-device** via `S3SigV4Signer.kt` and `UniversalS3Client.kt`:
- **Android Keystore AES-256-GCM Encryption**: Access Key IDs and Secret Access Keys are encrypted at rest in hardware-backed Keystore and never uploaded to Firestore or printed in logs/toasts.
- **Live Connection Test**: Runs a real `ListObjectsV2?max-keys=1` probe with round-trip latency and actionable HTTP 403/404/301 diagnostics.
- **Built-In Bucket Browser**: Traverse folders, inspect file sizes, import any media file straight into your Library, or stream directly.
- **Safe Watch-Party Sharing**: Hosts upload once via direct on-device S3 Multipart Upload (8 MiB parts with retry & abort cleanup) and publish either an **expiring SigV4 presigned GET URL** (1h–168h) or their optional **Custom Public CDN URL**—never exposing secret credentials.

### Mint Obsidian (OLED) & Mint Slate (Non-OLED LCD) Theme Suite
- **Mint Obsidian** *(Default)*: Signature `#CCFFEE` mint luminescence over true `#060A09` OLED obsidian surfaces.
- **Mint Slate (Non-OLED LCD)**: Calibrated `#141B1A` elevated slate surfaces designed specifically for IPS/LCD panels to prevent black crush and backlight haloing.
- **Mint Daylight (Light Mode)** + 5 classic presets (`Obsidian Violet`, `Cyber Cyan`, `Sakura Rose`, `Emerald Pulse`, `AMOLED Mono`) — every theme verified for **WCAG AA (>= 4.5:1)** contrast.

### 120Hz Native Motion & Zero-Jank Architecture
- Negotiates the display's highest native refresh mode (90Hz / 120Hz / 144Hz) via `WindowManager.LayoutParams.preferredDisplayModeId` with a toggle in Studio.
- Audio-reactive ambient glow and visualizer canvases observe a decoupled `StateFlow<Float>` inside the draw phase (`drawBehind`), eliminating scroll/layout recompositions and avoiding expensive `Modifier.blur()` calls inside lazy lists.

### Spatial ASS / SRT / WebVTT Subtitle Studio
- Full `[Script Info]` (`PlayResX`/`PlayResY`), `[V4+ Styles]`, and inline ASS tag support: `\an1`–`\an9`, `\pos(x,y)`, `\move(x1,y1,x2,y2,t1,t2)`, `\frz`, `\bord`, `\shad`, `\fs`, `\1c`/`\3c`/`\4c`, `\alpha`, `\b`, `\i`, `\u`, `\s` (with automatic `\p1..4` vector drawing filter).
- **Accurate Board & Sign Positioning**: Projects ASS script coordinates directly onto the active cropped/fitted video rectangle (`computeRenderedVideoRect` + `projectAssPoint`), keeping translated signs and board captions locked above on-screen boards instead of bunching at the bottom.
- **Full Style Studio**: 3 ASS override modes (*Respect ASS*, *Keep Layout + Custom Font/Border*, *Override All*), 5 bundled local `.ttf` fonts, true double-pass outline strokes, border width & color, drop shadow depth & opacity, background box color & opacity, line spacing, vertical margins, sync offset + Auto-Sync, and **Dual Subtitles** mode.

### Compact Pro Video Player & 26+ Theater Features
- **Full-Opening Scrollable Drawers**: 368dp side inspector in landscape; full-height scrollable sheets (`skipPartiallyExpanded = true`) in portrait.
- **Smart Auto-Rotation**: Portrait everywhere by default -> auto-rotates to sensor-landscape when playback starts -> restores portrait on exit, with a one-tap manual Rotate toggle and Settings switch.
- **Aspect & Cropping Cycle**: `Original (Fit)` -> `Fill / Crop (Zoom)` -> `Stretch` -> `16:9 Cinema` -> `4:3 Classic`.
- **Pro Playback Toolkit**:
  1. Press-and-hold anywhere for **2.0x speed** with floating pill
  2. One-tap **+85s OP/ED Skip** (configurable 15–180s)
  3. **Screen Lock** (anti-accidental touch) + **Picture-in-Picture (PiP)**
  4. **Edge Gesture Deadzones** (left brightness, right volume, horizontal seek preview, double-tap +/-10s)
  5. **Hardware 5-Band Equalizer** (Flat, Cinema, Anime Voice, Deep Bass, Night Clarity) + **LoudnessEnhancer Night Boost (100%–200%)**
  6. **Audio Track & Subtitle Track Picker** + **Audio Sync Delay (-5s..+5s)**
  7. **Sleep Timer** (15m / 30m / 45m / 60m / End of Episode) with smooth 5-second audio fade-out
  8. **A-B Loop** (set Point A, Point B, or clear)
  9. **Frame Stepping** (`-1f` / `+1f`) when paused
  10. **Clean Frame Snapshot** saved directly to Android `Pictures/Kuro` via MediaStore
  11. **Video Color Grade & Eye-Care Filter** (Contrast, Saturation, Brightness Boost, Warm Amber Tint)
  12. **Stats for Nerds HUD** (codec, resolution, bitrate, buffer health, active refresh rate, sync drift)
  13. **Timestamped Scene Bookmarks** saved locally in Room
  14. **Up-Next Auto-Queue** (automatic countdown to the next episode in the series)
  15. **Watch-Party Floating Emoji Reactions**, **Host Force-Sync**, **E2EE Chat**, **Voice Lounge**, **Direct Playback Local File Sync**, and **QR Invite Card**

### Series-First Library & Series Detail
- **Category Tabs with Series Counts** (`All`, `Watching`, `Plan to Watch`, `Completed`, `Favorites`, plus custom `+ Category` creation).
- **Continue Watching Rail** with remaining time badges and progress bars.
- **Series Poster Grid** (`2-Col`, `3-Col`, or `List`) featuring top-left Mint **Unwatched Count** badges, top-right **Cloud Provider** badges (`R2` / `S3` / `DO` / `B2` / `MINIO` / `LOCAL`), and bottom-right **One-Tap Quick-Resume** buttons.
- **Series Detail Screen**: Poster + metadata header, action strip (`Category`, `Watch Party`, `AniList Sync`, `Vault`), expandable synopsis + genre chips, episode list with reverse sort, hide-watched toggle, mark-watched checkboxes, per-episode progress & vault downloads, and floating **Resume** FAB.

---

## Architecture Overview

| Layer | Technologies |
| :--- | :--- |
| **UI & Motion** | Jetpack Compose, Material 3, Custom 120Hz `WindowInsets` & draw-phase audio glow |
| **Playback Engine** | AndroidX Media3 / ExoPlayer, `Equalizer`, `LoudnessEnhancer`, `SubtitleEngine` (ASS/SRT/VTT) |
| **Local-First Persistence** | Room v3 (`library_items`, `playlists`, `bookmarks`, `categories`, `vault_items`), DataStore Preferences, Android Keystore AES-256-GCM |
| **Universal Cloud Storage** | Pure-Kotlin `S3SigV4Signer` + `UniversalS3Client` (OkHttp), plus optional `cloudflare-worker/` |
| **Watch-Party Sync** | Account-free Firestore relay scoped by secret room code (`allow list: if false`), AES-256-GCM E2EE chat, SHA-256 Direct Playback file fingerprinting |

---

## Building & Running Tests

```bash
# Assemble debug APK
gradle :app:assembleDebug

# Run all JVM & Robolectric unit tests (SigV4, ASS spatial projection, WCAG contrast, Backup crypto, Series organizer, Sync engine)
gradle :app:testDebugUnitTest

# Run Firestore Security Rules Emulator tests
firebase emulators:exec --only firestore "node --test firestore.test.js"

# Run optional Cloudflare Worker unit tests & typecheck
cd cloudflare-worker && npm test && npx tsc --noEmit
```

---

## Security & Privacy Model
- **Zero Cloud Account Tracking**: Kuro never asks for Google Sign-In or collects personal email addresses.
- **Hardware-Backed Secret Isolation**: S3/R2/Spaces/B2 credentials and JWT tokens are encrypted with Android Keystore AES-256-GCM and never leave the device unless you explicitly opt in to exporting a passphrase-encrypted `.kurobak` archive.
- **Room Capability Security**: Watch Party rooms cannot be listed (`allow list: if false`); viewers must know the host's invite code or scan the QR card. Local `content://` and `file://` URIs are strictly rejected by both the client and Firestore rules.
