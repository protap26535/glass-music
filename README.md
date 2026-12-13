# Glass Music 🎵 ✨

<div align="center">

[![Android SDK](https://img.shields.io/badge/Android%20SDK-35-blue.svg)](https://developer.android.com)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-M3-brightgreen.svg)](https://developer.android.com/jetpack/compose)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0+-purple.svg)](https://kotlinlang.org)
[![Supabase](https://img.shields.io/badge/Backend-Supabase%20%26%20Edge%20Functions-orange.svg)](https://supabase.com)
[![License](https://img.shields.io/badge/License-Proprietary-red.svg)](#-license)

**A Premium, Apple-Inspired Liquid Glass Music Player & 365-Day Listening Analytics Ecosystem for Android.**

</div>

---

## 📖 Table of Contents
1. [About Glass Music](#-about-glass-music)
2. [Screenshots](#-screenshots)
3. [Core Features](#-core-features)
4. [UI & Design Philosophy](#-ui--design-philosophy)
5. [Technology Stack](#-technology-stack)
6. [Project Architecture](#-project-architecture)
7. [Backend & Database Structure](#-backend--database-structure)
8. [Installation & Setup](#-installation--setup)
9. [Configuration & Secrets](#-configuration--secrets)
10. [Admin Studio & Management](#-admin-studio--management)
11. [Music Wrapped & Continuous Analytics](#-music-wrapped--continuous-analytics)
12. [Repository Project Structure](#-repository-project-structure)
13. [Build & Release](#-build--release)
14. [Security & Privacy](#-security--privacy)
15. [Troubleshooting](#-troubleshooting)
16. [Credits & Developer](#-credits--developer)
17. [License](#-license)

---

## 🌟 About Glass Music

**Glass Music** is a state-of-the-art Android music player and streaming platform engineered with a luxurious **Liquid Glass** (frosted glass, specular highlights, dynamic refractions, and fluid animations) aesthetic. Beyond traditional offline playback and online streaming via Supabase and Cloudflare R2, Glass Music features a robust **365-day continuous listening analytics pipeline** and a strict **server-authoritative Music Wrapped** storytelling engine.

Glass Music bridges local media library management with cloud-backed community playlists, real-time sync, dynamic lyrics synchronization, administrative studio controls, and Spotify-style rich music link sharing.

---

## 📱 Screenshots

Explore the luxurious **Liquid Glass** UI, immersive music player, synchronized lyrics, admin tools, and 365-day Music Wrapped storytelling experience of Glass Music:

<table>
  <tr>
    <td align="center" width="50%">
      <b>Home & Online Streaming</b><br><br>
      <img src="assets/screenshots/home.png" width="280" alt="Glass Music Home Screen"><br>
      <sub><i>Liquid Glass home dashboard with online streaming spotlight and quick navigation</i></sub>
    </td>
    <td align="center" width="50%">
      <b>Immersive Music Player</b><br><br>
      <img src="assets/screenshots/music-player.png" width="280" alt="Glass Music Player Screen"><br>
      <sub><i>Dynamic ambient backdrop, stream indicators, and playback controls</i></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <b>Artists & Discography</b><br><br>
      <img src="assets/screenshots/artists.png" width="280" alt="Glass Music Artist Detail Screen"><br>
      <sub><i>Featured artist spotlight with curated song collections</i></sub>
    </td>
    <td align="center" width="50%">
      <b>Synchronized Lyrics & Karaoke</b><br><br>
      <img src="assets/screenshots/lyrics.png" width="280" alt="Glass Music Synchronized Lyrics Screen"><br>
      <sub><i>Real-time karaoke sync mode with glowing lyric highlight</i></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <b>Glass Music Wrapped</b><br><br>
      <img src="assets/screenshots/wrapped.png" width="280" alt="Glass Music Wrapped Story Screen"><br>
      <sub><i>Cinematic story storytelling with top artists, songs, and minutes listened</i></sub>
    </td>
    <td align="center" width="50%">
      <b>Playlists & Smart Mixes</b><br><br>
      <img src="assets/screenshots/playlists.png" width="280" alt="Glass Music Playlists Screen"><br>
      <sub><i>Smart favorites, recently played, and auto-generated Wrapped playlists</i></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="100%" colspan="2">
      <b>Settings & Account Preferences</b><br><br>
      <img src="assets/screenshots/settings.png" width="280" alt="Glass Music Settings Screen"><br>
      <sub><i>Account management, cache controls, equalizer effects, and song requests</i></sub>
    </td>
  </tr>
</table>

---

## 🚀 Core Features

### 🎧 Playback & Audio Engine
- **ExoPlayer & Media3 Integration**: Advanced foreground media session service supporting seamless local file playback and high-performance online streaming.
- **Queue Management**: Dynamic queue reordering, shuffle, repeat modes, loop detection, and smart playback persistence.
- **Offline Downloads**: High-speed file downloader with duplicate guards and offline cache managers.
- **ID3 & Metadata Tagging**: Automatic embedded artwork extraction and tag parsing via `mp3agic`.

### 📝 Lyrics Support
- **Hybrid Lyrics Resolver**: Supports synchronized `.lrc` files alongside real-time line-by-line scrolling and animated reveal effects (`LyricsRevealEffect`).

### 📂 Library & Discovery
- **Comprehensive Organization**: Dedicated views for Songs, Albums, Artists, and Genres.
- **Smart Playlists**: Create, edit, and backup local playlists (`PlaylistBackupManager`) as well as explore community public playlists.
- **Search & Recommendation**: Instant multi-criteria local search and online streaming recommendations.

### 🌐 Cloud & Authentication
- **Firebase Authentication & Credential Manager**: Secure Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
- **Guest Mode & Seamless Migration**: Automatic local guest identifier (`guest_<uuid>`) that tracks playback offline and migrates history atomically upon signing in.
- **Supabase Backend**: Fully relational PostgreSQL database storing listening events, sessions, wrapped snapshots, and community contributions.

### 👑 Admin Studio & Song Requests
- **Admin Portal**: Dedicated management interfaces for publishing songs, managing bulk uploads, handling incoming song requests (`AdminSongRequestsManager`), and dispatching push notifications.

### 🔗 Spotify-Style Music Sharing
- **Universal Link Previews**: Share any song via WhatsApp, Messenger, Telegram, Discord, SMS, or Email with rich Open Graph previews displaying cover artwork, title, artist, branding, and clickable redirect links.

---

## 💎 UI & Design Philosophy

Glass Music’s visual identity rejects generic Material chip designs in favor of a bespoke **Liquid Glass Design System**:
- **Frosted Surfaces & Translucency**: Multi-layered glass blur shaders, subtle translucent borders (`BorderHairline`), and depth layering (`GlassLevel`).
- **Dynamic Palette Extraction**: Real-time album art color sampling via `androidx.palette` to paint ambient background backdrops and dynamic player glow.
- **Gesture Physics & Motion**: Spring-based animations, fluid horizontal story carousels, and tactile touch feedback.

---

## 🛠 Technology Stack

- **Language**: [Kotlin 2.0+](https://kotlinlang.org)
- **UI Framework**: [Jetpack Compose & Material 3](https://developer.android.com/jetpack/compose)
- **Architecture**: MVVM (Model-View-ViewModel) with Kotlin Coroutines & StateFlow
- **Local Persistence**: [Room Database (SQLite)](https://developer.android.com/training/data-storage/room) with KSP
- **Networking & Serialization**: Retrofit, OkHttp (with logging interceptors), Moshi
- **Media & Audio**: AndroidX Media3 (ExoPlayer & MediaSession)
- **Image Loading**: [Coil](https://coil-kt.github.io/coil/)
- **Background Processing**: [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) for robust offline analytics synchronization
- **Cloud Backend**: Supabase (PostgreSQL, Storage Buckets, and Deno Edge Functions)
- **Identity & Security**: Firebase Auth, Firebase Firestore, App Check (Play Integrity), and Jetpack Credential Manager

---

## 🏛 Project Architecture

Glass Music follows strict separation of concerns following clean MVVM principles:

```
com.example/
├── data/           # Repositories, Supabase clients, Room entities, DAOs, and API models
├── player/         # ExoPlayer service, MediaSession, and playback state manager
├── ui/             # Jetpack Compose screens, ViewModels, navigation, and Liquid Glass effects
│   └── auth/       # Firebase authentication sheets and account manager
├── wrapped/        # Listening analytics tracker, calculator, scheduler, repository, and story UI
├── firebase/       # Firebase messaging, push notification helpers, and app check
├── cache/          # Artwork cache managers and disposable cache cleanup
└── util/           # LRC parser, file downloader, tag extractor, and share utilities
```

---

## 🗄 Backend & Database Structure

Glass Music relies on a robust Supabase backend with zero-trust Row Level Security (RLS) policies:
- **`listening_events` & `listening_sessions`**: Granular tracking table storing playback duration, completion status, skips, pauses, seeks, queue actions, and background telemetry.
- **`wrapped_snapshots_cache`**: Local and remote storage for precomputed personal and global statistical snapshots.
- **`songs`, `artists`, `playlists`, `community_playlists`**: Relational catalog data powering search, discovery, and community sharing.
- **`wrapped-api` Edge Function**: Server-authoritative Deno Edge Function (`supabase/functions/wrapped-api/index.ts`) handling time-validated snapshot generation and strict availability evaluation in the `Asia/Dhaka` timezone.

---

## ⚙️ Installation & Setup

### Prerequisites
- **Android Studio Ladybug / Koala** or newer
- **JDK 17**
- **Android SDK 35** (compileSdk / targetSdk)
- A Supabase project with the provided SQL migrations applied.

### Getting Started
1. **Clone the Repository**:
   ```bash
   git clone https://github.com/your-username/glass-music.git
   cd glass-music
   ```
2. **Configure Environment Variables**:
   Copy `.env.example` to `.env` in the root directory:
   ```bash
   cp .env.example .env
   ```
   Fill in your Supabase credentials and optional Gemini API keys in `.env` (or configure them securely via the AI Studio Secrets panel).
3. **Open in Android Studio**:
   Open the root folder in Android Studio. Gradle will automatically sync project dependencies.
4. **Run the App**:
   Select your emulator or physical Android device (API 26+) and click **Run**.

---

## 🔐 Configuration & Secrets

Glass Music injects configuration securely at build time via `BuildConfig` and the Secrets Gradle Plugin:
- **`SUPABASE_URL`**: Your Supabase project REST URL.
- **`SUPABASE_ANON_KEY`**: Public Supabase anonymous client key.
- **`R2_PUBLIC_BASE_URL`**: Optional Cloudflare R2 bucket public CDN domain.
- **`SHARE_BASE_URL`**: Optional custom web domain for shared link previews.

> [!CAUTION]
> **Never hardcode service-role keys, master passwords, or private Supabase secrets in client source code or version control.**

---

## 👑 Admin Studio & Management

Users designated with admin privileges (`admin@glassmusic.app` / custom grant) gain access to:
- **Admin Media Upload & Studio**: Direct publishing tools for catalog expansion.
- **Admin Notifications**: Broadcast push notifications to active users.
- **Song Requests Management**: Review, approve, or fulfill community song requests.

---

## 📊 Music Wrapped & Continuous Analytics

### ⏱ 365-Day Continuous Analytics
Listening analytics (`ListeningAnalyticsTracker`) record user playback events continuously throughout the year. Data is safely cached in Room offline and synchronized to Supabase via WorkManager when network connectivity is available.

### 📅 Strict Availability Schedule (`Asia/Dhaka`)
Wrapped presentations are strictly time-gated on the server and client:
1. **Yearly Wrapped (`Y`)**: Available exclusively from **January 1 to January 10** of year `Y+1`. Expires January 11 at 00:00:00.
2. **Quarterly Wrapped**:
   - **Q1** (Jan–Mar): Available **April 1–7** (Expires April 8).
   - **Q2** (Apr–Jun): Available **July 1–7** (Expires July 8).
   - **Q3** (Jul–Sep): Available **October 1–7** (Expires October 8).
   - **Q4**: No separate Quarterly Wrapped (covered by Yearly Wrapped).
3. **Zero-Archive Policy**: Once a window expires, all UI entry points, cards, stories, and cached payloads are completely purged. Historical analytics remain stored safely in Supabase for future years without data loss.

---

## 🗂 Repository Project Structure

```text
/
├── .aistudio/                  # AI Studio platform configuration
├── app/                        # Android application module
│   ├── build.gradle.kts        # App-level Gradle configuration & BuildConfig injects
│   └── src/main/
│       ├── AndroidManifest.xml # Permissions & Application declarations
│       ├── assets/             # Bundled font & asset resources
│       └── java/com/example/   # Kotlin source code package root
├── gradle/                     # Gradle wrapper & version catalogs (libs.versions.toml)
├── supabase/                   # Supabase SQL migrations & Deno Edge Functions
│   └── functions/wrapped-api/  # Server-authoritative Wrapped analytics Edge Function
├── .env.example                # Environment variables template
├── build.gradle.kts            # Project-level Gradle build file
├── metadata.json               # AI Studio platform sync metadata
└── settings.gradle.kts         # Gradle settings & repositories
```

---

## 📦 Build & Release

### Debug Build
```bash
./gradlew assembleDebug
```

### Release Build (Signed)
```bash
./gradlew assembleRelease
```
*Note: Release builds enforce ProGuard code optimization and shrinking (`isMinifyEnabled = true`).*

---

## 🔒 Security & Privacy

- **Zero-Trust RLS**: Supabase Row Level Security restricts users to accessing only their own listening data and public catalogs.
- **Token Authentication**: Secure Firebase JWT validation headers (`X-Firebase-Auth`) on all privileged API requests.
- **Anti-Clock Tampering**: Server-authoritative time synchronization (`server_now_epoch_ms` + HTTP `Date` header) protects availability windows against local device date manipulation.

---

## 🛠 Troubleshooting

| Issue | Cause | Solution |
|---|---|---|
| **Build fails on missing Supabase config** | `.env` file missing or unpopulated | Copy `.env.example` to `.env` and supply valid Supabase URL and Anon Key. |
| **Google Sign-In fails** | Mismatched SHA-1 fingerprint | Run `./gradlew printSigningCertificates` and register your debug/release SHA-1 in Firebase Console. |
| **Wrapped reports unavailable** | Outside active UTC+6 publication window | Verify system clock or adjust test clock anchor (`WrappedScheduleManager.wallClockProvider`) in test suites. |

---

## 👥 Credits & Developer

- **Developer**: PROTAP
- **Project**: Glass Music — Premium Liquid Glass Music Ecosystem

---

## 📄 License

Copyright © 2026 PROTAP. All rights reserved. This software and associated documentation files are proprietary and confidential. Unauthorized copying, distribution, or modification is strictly prohibited.
