# HearthLink — Offline LAN Home Video Intercom & Smart Baby Monitor (Android)

**HearthLink** is a **100% offline, serverless, peer-to-peer (P2P) Android application** built with **Kotlin** and **Jetpack Compose (Material 3)** that turns your phones and Smart TVs on the same home Wi-Fi network into a private **Family Video Intercom**, **Smart TV Video Mirror**, and **AI-Powered Baby Monitor** — with **zero internet connection, zero accounts, and zero external servers**.

> **Privacy First:** Audio, video, baby cry detection, motion analysis, and signaling stay strictly inside your local home Wi-Fi subnet (`LAN`). Nothing ever leaves your router.

---

## Why HearthLink?

Most home intercoms and baby monitors require cloud accounts, monthly subscriptions, or external STUN/TURN servers. **HearthLink** eliminates every external dependency:

- **Works Without Internet:** Operates entirely over your local Wi-Fi router (or even a local hotspot).
- **Zero-Server Peer Discovery:** Uses Android **NSD / mDNS** (`_homeintercom._tcp.`) to automatically find family phones and TVs on your Wi-Fi, with a **Manual IPv4 Connect** fallback if your router blocks multicast.
- **Repurposes Old Android Phones:** Supports **Android 7.0+ (API 24)** up to **Android 15/16**, so an old spare phone becomes a dedicated nursery monitor with OLED Blackout Mode.
- **Smart TV Ready:** Cast caller video fullscreen to any Smart TV web browser (LG, Samsung, Android TV) while keeping your microphone and audio on your phone.

---

## Core Features

### 1. Family Video & Audio Intercom (LAN P2P WebRTC)
- **Automatic Device Directory:** Displays saved family contacts (with live Online/Offline status and dynamic DHCP IP updates in Room DB) alongside newly discovered LAN peers.
- **Direct WebRTC Calling:** Uses local host ICE candidates only (`iceServers = emptyList()`) for sub-second LAN connections.
- **Tap-to-Fullscreen Video UI:** Tap anywhere on an active video call to smoothly slide away the top HUD and bottom controls for a 100% unobstructed view of the caller.
- **Adaptive Low-Bandwidth Controls:** Hardware Acoustic Echo Cancellation (AEC) & Noise Suppression, plus live bitrate presets (`HD 720p`, `Balanced 480p`, and `Low Bandwidth / Audio Priority` at ~180 kbps for weak multi-floor Wi-Fi).
- **Lock-Screen Incoming Calls:** Persistent Foreground Service + `FullScreenIntent` high-priority notifications wake the screen for incoming family calls.

### 2. Smart TV Video Mirroring & Android TV Receiver Mode
- **Send Video to TV (Browser Relay):** During any active call, tap **TV View** to launch an embedded local HTTP/WebSocket server on port `8080` (`http://<phone-ip>:8080`) with an offline-generated QR code.
- **Split Video & Audio:** Any Smart TV browser opens the receive-only WebRTC video stream fullscreen (`muted`), while your voice microphone and call audio stay natively on your phone.
- **Dedicated TV Mode:** Toggle **TV Mode** if you install the APK directly on an Android TV / Google TV (`LEANBACK_LAUNCHER` supported) to auto-answer incoming family video calls fullscreen.

### 3. AI Smart Baby Monitor (Baby Station + Parent Receiver)
Turn an old Android phone into a **Baby Station** and monitor it from one or more **Parent Phones**:

- **On-Device Baby Cry Detection (100% Offline):** Analyzes live `AudioRecord` PCM streams with **MediaPipe Tasks Audio (`yamnet.tflite`)** to classify `"Baby cry, infant cry"`, `"Crying, sobbing"`, and `"Whimper"` alongside a configurable dBFS sound threshold.
- **On-Device Motion Detection:** Uses **CameraX `ImageAnalysis`** (`Y`-plane luminance frame-differencing) with a Low/Medium/High sensitivity slider and configurable cooldown timer (`5s`, `15s`, `30s`).
- **Low-Light Enhancement & OLED Blackout Mode:** Gently raises camera exposure compensation without harsh flash light, and dims/blacks out the screen (`#000000`) while holding a `PARTIAL_WAKE_LOCK` so no screen glow wakes the baby.
- **Per-Device Opt-In Watch Alerts (Privacy for Extended Family):** Non-monitoring family phones (e.g., grandparents' phones using the intercom) will **not** receive baby alarms unless they explicitly turn on **Watch Alerts** for that Baby Station on their own device.
- **Parent Push-to-Talk Soothing Audio:** Live video & nursery audio starts with the parent's microphone **muted by default** so background noise never startles the baby. Use **Hold to Talk** (or **Lock Mic**) to soothe your baby over the Baby Station's speaker.

### 4. Instant Full Shutdown (`Exit`)
- Tap **Exit** from the home screen or directly from the **Android Notification Bar** to cleanly shut down all active calls, Baby Station sensors, `WakeLock`, mDNS broadcasting, Ktor local servers, and the Foreground Service—zero background battery usage when you don't need it.

---

## Architecture & Tech Stack

Built following **MVVM + Clean Architecture**:

| Layer | Technology |
| :--- | :--- |
| **Language & Async** | Kotlin, Coroutines, `StateFlow` / `SharedFlow` |
| **UI & Design** | Jetpack Compose, Material Design 3, Navigation Compose, Edge-to-Edge |
| **Peer Discovery** | Android `NsdManager` (`_homeintercom._tcp.`) + `WifiManager.MulticastLock` + Manual IPv4 ping |
| **Local Signaling & TV Relay** | Embedded **Ktor CIO** WebSocket & HTTP server (`:8989` signaling, `:8080` TV viewer) |
| **Media Streaming** | **Stream WebRTC Android** (`org.webrtc` LAN-only ICE, `VideoTextureViewRenderer`, `JavaAudioDeviceModule` AEC/NS) |
| **On-Device AI & Vision** | **CameraX** (`ImageAnalysis` motion detection) + **MediaPipe Tasks Audio** (`yamnet.tflite`) |
| **Persistence** | **Room Database** (saved contacts & nursery alert logs) + **DataStore Preferences** (device UUID, nickname, thresholds, watch alert opt-ins) |
| **QR Code Generation** | **ZXing Core** (offline QR bitmap rendering for Smart TV URLs) |
| **Background Reliability** | Foreground Service (`connectedDevice \| camera \| microphone`), `FullScreenIntent`, `PARTIAL_WAKE_LOCK` |

---

## Local Network Ports & Protocol

| Service | Port | Protocol | Purpose |
| :--- | :--- | :--- | :--- |
| **mDNS Discovery** | UDP `5353` | DNS-SD (`_homeintercom._tcp.`) | Advertises `uuid`, `name`, and `role` on LAN |
| **P2P Signaling** | TCP `8989` | WebSocket (`/ws`) & HTTP (`/health`) | `CALL_REQUEST`, `CALL_ACCEPT`, `SDP_OFFER`, `SDP_ANSWER`, `ICE_CANDIDATE`, `ALARM_EVENT`, `WATCH_SUBSCRIBE`, `PUSH_TO_TALK_STATE`, `HANGUP` |
| **Smart TV Viewer** | TCP `8080` | HTTP (`/`) & WebSocket (`/tv-ws`) | Serves offline HTML5 receive-only WebRTC video viewer page |
| **WebRTC Media** | Dynamic UDP | RTP / SRTP / ICE Host | Direct device-to-device LAN media stream |

---

## Quick Start Guide

### Family Video Intercom
1. Install **HearthLink** on two or more Android devices connected to the same Wi-Fi network.
2. Grant Camera, Microphone, Notification, and Nearby Wi-Fi permissions when prompted.
3. Devices appear automatically under **Nearby on Home Wi-Fi** (tap **Save** to bookmark them, or use **Manual IP** to connect by IPv4 address).
4. Tap **Video** or **Audio** to start a direct LAN call. Tap the video during a call to toggle fullscreen controls.

### Smart Baby Monitor
1. **On the Nursery Phone (Old Android Phone):**
   - Open the **Station Setup** tab, adjust Motion Sensitivity, Sound Threshold, and Baby Cry AI settings, and allow battery optimization exemption for overnight reliability.
   - Tap **Arm Station** and optionally **Blackout** to turn the screen pure black.
2. **On the Parent Phone(s):**
   - Open the **Baby Monitor** tab.
   - Toggle **Watch Alerts Enabled** **ON** only on the phones that should ring for cry/motion alarms.
   - Tap **Watch & Soothe** anytime to view live video/audio and press **Hold to Talk** to speak to the nursery.

### Cast Call Video to Smart TV
1. While in an active call or nursery view, tap **TV View**.
2. Scan the QR code or open `http://<your-phone-ip>:8080` in your Smart TV's browser.
3. The remote video plays fullscreen on your TV while your phone handles microphone and audio.

---

## Building from Source

1. Clone this repository and open it in **Android Studio** (or build via Gradle CLI).
2. Ensure JDK 11+ and Android SDK 36 (`minSdk 24`, `targetSdk 36`) are configured.
3. Build the debug APK:
   ```bash
   gradle :app:assembleDebug
   ```
4. Install on connected devices over USB/Wi-Fi and launch **HearthLink**.

### Automated GitHub Release APKs
This repository includes `.github/workflows/release-apk.yml`, which automatically builds, aligns (16 KB page-aligned), signs (**v1 + v2 + v3** APK Signature Schemes), and verifies a non-debuggable **Release APK** whenever you publish a new **GitHub Release**:
- **Zero-Config Default:** Builds `:app:assembleRelease` (`debuggable=false`) with a valid release certificate (`2024–2045` UTCTime window) so any Android 7.0–16 device can install it directly. *(Uninstall any older debug/AI Studio build first if signatures differ.)*
- **Consistent Production Keystore (Recommended):** Add repository secrets `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD` (and optional `KEY_ALIAS` — auto-detected if omitted) in **Settings → Secrets and variables → Actions** so future releases update seamlessly in-place.

---

## Permissions Explained

- `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `NEARBY_WIFI_DEVICES`: Used strictly for local Wi-Fi mDNS discovery, peer-to-peer WebSocket signaling, and WebRTC LAN media—never for internet traffic.
- `CAMERA`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`: Used for video/audio intercom calls, Push-to-Talk, motion detection, and on-device cry classification.
- `FOREGROUND_SERVICE*`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`, `WAKE_LOCK`, `VIBRATE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`: Used to receive incoming calls and urgent baby alerts reliably while locked or overnight.

---

**Topics / Keywords:** `android` `kotlin` `jetpack-compose` `webrtc` `offline-intercom` `lan-video-call` `baby-monitor` `baby-cry-detection` `yamnet` `mediapipe` `camerax` `ktor` `nsd` `mdns` `smart-tv` `p2p` `no-internet` `serverless`
