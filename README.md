# HearthLink — Offline Local Wi-Fi Communication, Media Server & AI Baby Monitor (Android)

**HearthLink** is a **100% offline, serverless, peer-to-peer (P2P) Android application** built with **Kotlin**, **Jetpack Compose (Material 3)**, **WebRTC**, and **Ktor** that turns any home router, apartment Wi-Fi, office WLAN, or mobile hotspot into a complete **free internal communication and media network** — with **zero internet connection, zero cloud accounts, zero servers, and zero monthly fees**.

> **Built for Local Wi-Fi Independence:** Video & voice calls, group conferences, screen sharing, Telegram-style LAN chat, high-speed file & movie streaming, Smart TV mirroring, browser portals for iPhones/laptops, and AI nursery monitoring stay 100% inside your local Wi-Fi subnet (`LAN`). Nothing ever touches external servers.

---

## Why HearthLink?

Whether you are connecting rooms at **home**, floors across an **apartment building**, teams in an **office or school Wi-Fi**, or devices connected to a **phone hotspot**, HearthLink unlocks everything modern networks can do locally:

- **100% Zero-Internet Calling & Messaging:** Free 1:1 & multi-party HD video/voice calls, screen sharing, and encrypted offline chat with zero SIM card or cellular minutes needed.
- **No App Required for Guests (iPhone, iPad, Mac, Windows, Linux):** One tap generates an HTTPS WebRTC portal link + QR code so laptops and iPhones join calls or watch the baby monitor straight from Safari/Chrome.
- **Instant Wi-Fi HTTP File & Movie Server:** Pick any files or entire folders from Android's File Manager and host instant `HTTP 206` byte-range streaming & download links—watch 4K movies in VLC/browsers with scrubbing or share large APKs/documents across the building at full Wi-Fi speed.
- **True Multitasking Picture-in-Picture (PiP):** Keep an eye on the other caller, baby monitor, or shared screen in a **System PiP** window over other apps, or switch inside HearthLink between **Fullscreen**, **Half-Page Split**, **Draggable Mini PiP**, and **Hidden Call Bar**, plus **Notification Bar Mute & End Call**.
- **AI-Powered Baby Monitor:** Repurposes any Android 7.0+ spare phone into a smart nursery station using offline **YAMNet** cry classification and **CameraX** luminance radar—alerting only opted-in parent phones.

---

## Complete Feature Suite

### 1. 1:1 & Group Video / Voice Calls + Screen Sharing (LAN P2P WebRTC)
- **Zero-Server Sub-Second Connections:** Uses local host ICE candidates (`iceServers = emptyList()`) over Wi-Fi/Ethernet/Hotspot for crystal-clear low-latency calls.
- **WhatsApp / Telegram-Style Group Mesh Calls:** Start group video or voice calls, upgrade an active 1:1 call seamlessly to a multi-person room (**Add Person**), or discover & join live calls on the network.
- **Full-Audio Screen Sharing (1:1 & Group):** Share your phone screen cleanly in both 1:1 and group calls via Android `MediaProjection` Foreground Service without cutting off microphone audio.
- **Interactive In-Call Controls:** Raise Hand (`PanTool`), animated floating **Emoji Reactions**, **In-Call Text Chat**, live **Bitrate Presets** (`HD 720p`, `Balanced 480p`, `Audio-Priority Low BW`), real-time **Video FX Filters** (`Natural`, `Night Boost`, `Warm`, `Privacy Blur`), and 1-tap **Snapshot Capture**.

### 2. Multitasking Picture-in-Picture & Notification Call Bar
- **Android System PiP (`API 26–36`):** Leaving the app during a video call, group call, baby stream, or screen share automatically pops the other participant's stream into a floating system Picture-in-Picture window with **Mute/Unmute** and **End Call** remote actions—so you can switch to other apps freely without dropping video or audio.
- **4 Resizable In-App Window Modes:** While browsing HearthLink's chats, Wi-Fi File Server, or settings during a call, resize the call seamlessly between:
  - **Fullscreen:** Edge-to-edge call stage with auto-hiding HUD.
  - **Half-Page Split:** Docks the remote participant's video on top while you browse chats/files in the bottom half.
  - **Draggable Mini PiP:** Movable floating corner video card showing the other caller with 1-tap expand/half/hide/end buttons.
  - **Hidden Call Bar:** Collapses video into a compact status bar (`In Call • Name | Mic | Show | End`) so nothing obstructs your screen.
- **Notification Bar Call Controls:** Active background calls keep audio running smoothly and provide direct **Mute / Unmute** and **End Call** buttons (plus **Answer** / **Decline** for incoming calls) right in the Android notification shade.

### 3. Local Wi-Fi HTTP File & Media Server (`/files`) + 4-Stream Transfer
- **Host Any Files or Folders Over HTTP (`HTTP 206 Partial Content`):**
  - Open **Wi-Fi File Server** on the home screen, select multiple files or an entire folder via Android's zero-permission Storage Access Framework (`OpenMultipleDocuments` / `OpenDocumentTree`), and get an instant tokenized Web Portal URL + QR code.
  - Anyone on your Wi-Fi—Android, iPhone Safari, Windows/Mac browsers, Smart TVs, or **VLC Media Player**—can browse `/files`, stream videos/music inline with full byte-range timeline seeking (`Accept-Ranges: bytes`), copy direct stream URLs, or download multi-GB files at full router throughput.
- **4-Stream Parallel LAN File Transfer (In-Chat):**
  - Send high-speed multi-gigabyte movies, archives, photos, and documents directly in chat using up to **4 parallel TCP streams** with live MB/s speed progress and cancellation.

### 4. Non-Android Browser Portal (`iPhone / iPad / Laptop`) + Smart TV Mirroring
- **Built-in Local TLS Proxy (`:8443`) + Self-Signed SAN Certificate:** Automatically upgrades browser call links (`/call`) and nursery links (`/baby`) to local HTTPS so modern browsers grant WebRTC camera & microphone access on private LAN IPs without internet.
- **Flexible Guest Join Modes:** Web guests can choose which camera to share, join with **Voice Only**, **Watch Only (1-Way)**, or **Decline**—plus jump straight to **Browse Shared Wi-Fi Files** (`/files`).
- **Smart TV Mirroring (`/tv`) & Android TV Receiver Mode:** Cast incoming caller video fullscreen to any Smart TV browser while keeping microphone & earpiece/speaker audio on your phone, or toggle **TV Mode** on Android TV / Google TV (`LEANBACK_LAUNCHER`) to auto-answer family video calls hands-free.

### 5. Telegram-Style Direct & Group LAN Chat (Bilingual EN / FA)
- **Offline Direct & Group Threads:** Send text replies, inline voice notes, photos, videos, and large files on Wi-Fi with zero cloud storage.
- **Read Receipts & Expanded Reactions:** Telegram-style delivery status ticks (`Queued` → `Delivered` → `Blue Read Receipts`), message replies, and categorized multi-emoji reactions.
- **Save to Gallery & Smart Storage Caps:** Save any sent or received photo, video, voice note, or document straight to **Gallery / Downloads** or via **Save As...**. Includes removable media attachments ("delete media, keep text") plus automatic **30-day history cleanup** and a strict **2.00 GB local cache cap** so phones never run out of storage.
- **Bilingual UI (English & Persian / فارسی):** Full instant switching between LTR English and RTL Persian across every screen and dialog.

### 6. AI Smart Baby Monitor & Nursery Station
- **Offline Acoustic Cry Detection (`yamnet.tflite`):** Live `AudioRecord` PCM classification identifies infant crying, sobbing, and whimpering alongside configurable dBFS thresholds and live **ML Acoustic Spectrum**.
- **Computer Vision Motion Radar (`CameraX`):** Uses Y-plane frame differencing with **Crib-Center ROI weighting**, automatic low-light detection, **Night Boost** exposure adjustment, and a live 4×4 motion heatmap.
- **Soothing Sound Synthesizer & Blackout Mode:** Plays gentle procedural **Pink Rain** or **Heartbeat** audio (auto-triggered on cry detection if enabled) and supports `#000000` OLED Blackout screen lock.
- **Extended-Family Privacy & Safe Talkback:** Alerts ring *only* on parent devices that explicitly enable **Watch Alerts**; nursery connections start with parent mic **muted by default** with **Hold to Talk / Lock Talk**.

### 7. Multi-Router Discovery, Hotspot Mode & LAN Security
- **Triple-Layer Discovery:** Combines **mDNS/NSD** (`_homeintercom._tcp.`), **UDP Subnet Broadcast** (`:8990` with multi-interface Wi-Fi + Hotspot AP detection), and **Manual IP / `hearthlink://connect` Direct Links**.
- **Automatic Dynamic Port Fallback:** If preferred ports (`8989`, `8080`, `8443`, `8991`, `8990`) are occupied by other apps or multiple instances, HearthLink automatically binds cleanly to the next available ports (`8081`, `8444`, etc.) and advertises live ports over discovery.
- **Zero-Trust LAN Protection:** HMAC-SHA256 signed & optional PIN-encrypted signaling envelopes, token-authenticated HTTP/WebSocket portals with 1-tap token rotation, per-IP rate limiting, and TLS-protected WebRTC media.

---

## Architecture & Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language & Concurrency** | Kotlin, Coroutines, `StateFlow` / `SharedFlow` |
| **UI & Navigation** | Jetpack Compose, Material Design 3, Navigation Compose, Edge-to-Edge, Adaptive Window Size Classes, Android System PiP |
| **Peer Discovery** | Android `NsdManager` (`_homeintercom._tcp.`) + Multi-Interface UDP Broadcast (`:8990`) + Direct `hearthlink://connect` Links |
| **Signaling, Portal & HTTP File Server** | Embedded **Ktor CIO** WebSocket & HTTP Server (`:8989` signaling, `:8080` TV / HTTP Range File Server, `:8443` TLS Proxy) |
| **Parallel High-Speed Transfer** | Custom multi-stream TCP file engine (`:8991`, up to 4 concurrent streams with SHA-256 verification) |
| **Media & Screen Share** | **Stream WebRTC Android** (`1.3.10`), LAN-only ICE, `MediaProjection` screen capture, `JavaAudioDeviceModule` AEC/NS, custom YUV video FX |
| **On-Device AI & Vision** | **CameraX** (`ImageAnalysis` 4×4 ROI motion & luma radar) + **MediaPipe Tasks Audio** (`yamnet.tflite`) |
| **Persistence** | **Room Database** (contacts, nursery alerts, chats, call logs) + **DataStore Preferences** (device UUID, language, security PIN, thresholds) |
| **QR Code Engine** | **ZXing Core** (`3.5.4`) for offline QR bitmap generation |
| **Background Reliability** | Typed Foreground Service (`connectedDevice \| camera \| microphone \| mediaProjection`), `FullScreenIntent`, Notification Call Actions |

---

## Local Network Ports & Protocol

| Service | Default Port (Auto-Fallback) | Protocol | Purpose |
| :--- | :--- | :--- | :--- |
| **mDNS Discovery** | UDP `5353` | DNS-SD (`_homeintercom._tcp.`) | Advertises `uuid`, `name`, `role`, and live signaling port on LAN |
| **UDP LAN Beacon** | UDP `8990` | UDP Broadcast JSON | Fast cross-interface Wi-Fi / Hotspot discovery when mDNS is filtered |
| **P2P Signaling & Chat** | TCP `8989+` | WebSocket (`/ws`) & HTTP (`/health`) | Signed/encrypted call signaling, group mesh coordination, baby alarms, chat sync |
| **HTTP Portal & File Server** | TCP `8080+` | HTTP (`/files`, `/share/{id}/{name}`, `/tv`, `/hearthlink.cer`) | **HTTP 206 byte-range file/movie hosting** + Smart TV web viewer |
| **HTTPS Browser Call Portal** | TCP `8443+` | TLS 1.2/1.3 Proxy (`/call`, `/baby`, `/web-ws`, `/baby-ws`) | Self-signed SAN TLS proxy unlocking Safari/Chrome camera & mic on iPhone & laptops |
| **Parallel File Transfer** | TCP `8991+` | Multi-Stream TCP Range Pull | High-throughput up-to-4-stream chat media & large file transfers |
| **WebRTC Media** | Dynamic UDP | RTP / SRTP / ICE Host | Direct device-to-device P2P audio, camera, and screen streams |

---

## Quick Start (Home, Building, or Hotspot)

### Connect Devices on Wi-Fi or Hotspot
1. Install **HearthLink** on Android phones/tablets/TVs sharing the same Wi-Fi router (or turn on a Mobile Hotspot on one phone and connect the rest).
2. Devices appear automatically under **Nearby on Home Wi-Fi** (or paste a **Copy Direct Link** / IPv4 in **Manual IP** on segmented building networks).
3. Tap **Video**, **Audio**, **Chat**, or **Group Call**. Press Back or use the top **PiP** menu to switch to **Mini Floating PiP**, **Half-Page Split**, **Hidden Bar**, or **Pop Out App** while multitasking.

### Host & Stream Files Over HTTP (`/files`)
1. Tap **Wi-Fi File Server** on the Intercom screen.
2. Tap **Add Files** (select movies, photos, APKs, PDFs) or **Add Folder** (share an entire folder with zero extra permissions).
3. Share the **HTTP Portal Link** or **QR Code** (`/files?token=...`) to any browser, iPhone, laptop, or Smart TV on the building Wi-Fi—stream video with instant seeking or download directly.

### Non-Android Devices (iPhone, iPad, Windows, Mac)
1. Tap **Web / iOS Link** (or **Nursery Web Monitor Link** inside Baby Station).
2. Scan the QR code or open the `https://<phone-ip>:8443/...` URL on Safari/Chrome. On first visit, tap **Show Details / Advanced → Proceed** (100% private local network).

---

## Building from Source

1. Clone this repository and open it in **Android Studio** (or build via Gradle CLI).
2. Ensure JDK 17+ and Android SDK 36 (`minSdk 24`, `targetSdk 36`) are configured.
3. Build the debug APK or run unit tests:
   ```bash
   gradle :app:assembleDebug
   ```
4. Automated GitHub Release workflow (`.github/workflows/release-apk.yml`) builds, 16 KB page-aligns, v1+v2+v3 signs, and verifies every release APK cleanly.

---

## Permissions Explained (Google Play Policy Compliant)

HearthLink follows strict **least-privilege** and **Google Play Policy** principles:
- **Zero Broad Storage Permissions:** Never requests `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, or `READ_MEDIA_*`! Uses the zero-permission Android **Photo Picker** (`PickVisualMedia`) and **Storage Access Framework** (`OpenDocument` / `OpenMultipleDocuments` / `OpenDocumentTree`) + `MediaStore` export.
- **Local Network Only:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `NEARBY_WIFI_DEVICES` are used exclusively for LAN Wi-Fi P2P discovery, signaling, WebRTC, and local HTTP/TLS portals.
- **Media & Background Reliability:** `CAMERA`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `FOREGROUND_SERVICE*`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`, `WAKE_LOCK`, `VIBRATE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

---

**Topics / Keywords:** `android` `kotlin` `jetpack-compose` `webrtc` `offline-intercom` `lan-video-call` `group-video-call` `screen-sharing` `picture-in-picture` `http-file-server` `http-range-206` `baby-monitor` `yamnet` `camerax` `ktor` `nsd` `mdns` `smart-tv` `p2p` `no-internet`
