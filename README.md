<div align="center">

<img src="assets/icons/puremusic.svg" alt="PureMusic" width="140"/>

# PureMusic

[![Android](https://img.shields.io/badge/Android-10%2B-34A853?style=flat-square&logo=android&logoColor=white)](https://github.com/LycosLane/puremusic)
[![Release](https://img.shields.io/github/v/release/LycosLane/puremusic?style=flat-square&logo=github&color=673AB7&logoColor=white)](https://github.com/LycosLane/puremusic/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/LycosLane/puremusic/total?style=flat-square&color=00ACC1&logoColor=white)](https://github.com/LycosLane/puremusic/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-4285F4?style=flat-square)](LICENSE)

### [Download APK](https://github.com/LycosLane/puremusic/releases/latest) | [All Releases](https://github.com/LycosLane/puremusic/releases) | [Release Notes](RELEASE_NOTES.md)

</div>

> **A clean, privacy-first, open-source music player and personal mood mix engine for Android.**  
> High-speed Scoped SAF library scanning, background Media3 playback, offline Personal Mood Mix, 5-band Equalizer, non-destructive trim/fade, and direct MP3 ID3v2.3 tag writing. No account, no ads, and zero tracking.

---

## Features

| **Mood Mix & Party Mode** | **Queue & Library** |
| :--- | :--- |
| **Personal Mood Mix:** Similar to Surprise Me slider, 10-20 song energy flow (Ramp Up / Steady / Cool Down), Stay in Era. | **Now Playing & Mini-Player:** Always-on Previous, Play/Pause, and Next controls across every view. |
| **Party Mode DJ Crossfade:** Smooth 2-15s overlap transitions with optional soft BPM matching and mid-fade rewind. | **Full-Screen Queue:** Repeat X (`Off / 5 / 10 / 20`) loop window, Repeat All, upcoming shuffle, Edit-Mode group drag-and-drop, and batch edit. |
| **Smart Playlists:** Auto-generated *Top 12M*, *Recently Added*, and *Forgotten Favorites*. | **Save Queue as Playlist:** 6 scopes (queue, next X, session, played today, last X), prefill, overwrite guard. |
| **Smart Mix Builder:** Filter tracks quickly by related genres, BPM tolerance, and year/era. | **Fast Browsing:** Adaptive `0-9 / A-Z` Find grid, layered SAF Folders (plus flat toggle), Artist / Album Artist / Composer, Album Grid/List. |

| **Sound, Lyrics & Tagging** | **Privacy & Design** |
| :--- | :--- |
| **Custom 5-Band EQ & Sleep Timer:** Editable built-in presets (with Reset), unlimited custom presets, and sleep timer (`15/30/45/60m`). | **Zero Bloat:** No ads, no account, and zero background tracking. |
| **Opt-In Synced Lyrics:** Reads local `.lrc` / MP3 tags first, manual LRCLib lookup on demand, `-0.25s / +0.25s` timing nudge, selective `.lrc` disk export. | **Scoped Folder Access:** Fast delta library scanning without broad storage permissions. |
| **Audio Safety & Non-Destructive Trim:** ReplayGain normalization, Hearing Guard max volume cap, Start/End Trim, Fade-In/Out, Pitch, Speed, and Silence Skip. | **Adaptive Now Playing UI:** Cover-art palette tinting, grouped transport card, quick audio output switcher, Light/Dark themes with 6 accents, EN/DE switch. |
| **Complete Song Info & Multi-Format Tags:** 1-tap offline genres, online metadata diff, cover art, and direct writing to `.mp3`, `.m4a`, `.flac`, `.ogg`, and `.wav`. | **Portable Data:** Local playlists and JSON settings backup/restore. |

> **Compatibility:** Android 10+ (API 29) | Plays MP3, M4A, FLAC, OGG, Opus, and WAV files from your folders.

<!-- Screenshots ready to enable once captured in assets/screenshots/:
## Screenshots

<div align="center">
<table>
<tr>
<td align="center" width="25%">
<img src="assets/screenshots/now_playing.png" alt="Now Playing" width="190"/>
<br/><b>Now Playing</b>
</td>
<td align="center" width="25%">
<img src="assets/screenshots/mood_mix.png" alt="Personal Mood Mix" width="190"/>
<br/><b>Personal Mood Mix</b>
</td>
<td align="center" width="25%">
<img src="assets/screenshots/queue.png" alt="Queue & Repeat X" width="190"/>
<br/><b>Queue & Repeat X</b>
</td>
<td align="center" width="25%">
<img src="assets/screenshots/find.png" alt="Adaptive Find" width="190"/>
<br/><b>Adaptive Find</b>
</td>
</tr>
</table>
</div>
-->

---

## Installation

### Option 1: Direct APK Download
Download and install the latest signed APK from the [**GitHub Releases**](https://github.com/LycosLane/puremusic/releases) page.

### Option 2: F-Droid / Droid-ify / Neo Store (Recommended)
Add the LycosLane F-Droid repository for 1-tap installation and automatic updates:

1. Install **F-Droid**, **Droid-ify**, or **Neo Store** on your Android device.
2. Open **Repositories -> Add repository** and paste this URL:
   `https://lycoslane.github.io/fdroid/repo`
3. Refresh repositories, search for **PureMusic**, and tap **Install**.

### Option 3: Automatic Updates with Obtainium
[Obtainium](https://github.com/ImranR98/Obtainium/releases) lets you install and update Android apps directly from GitHub Releases with one tap:

1. Install Obtainium from its [GitHub Releases](https://github.com/ImranR98/Obtainium/releases) page (Obtainium can also track and update itself automatically).
2. Open Obtainium, tap **Add App**, and paste this repository URL:
   `https://github.com/LycosLane/puremusic`
3. Tap **Add**, then **Install**. Future releases will appear automatically with a 1-tap **Update** button.

### Option 4: Build from Source

```bash
git clone https://github.com/LycosLane/puremusic.git
cd puremusic
gradle assembleDebug
```

---

## Technical Details (For Developers)

<details>
<summary>Show technical architecture and implementation notes</summary>

* **UI & Architecture:** 100% Kotlin, Jetpack Compose, Material 3, AndroidX Palette cover tinting, in-memory `LruCache` bitmap caching (`CoverBitmapCache`), ART Baseline Profile (`androidx.profileinstaller`).
* **Playback & DSP:** AndroidX Media3 (`ExoPlayer` + `MediaSessionService`), custom `FadeAudioProcessor` for live PCM trim/fade/silence-skip/ReplayGain/Hearing Guard, Sonic pitch and speed shifting, dual-deck headroom-safe S-curve crossfade with `TBPM` tempo matching (`PartyMixCalculator`), and Sleep Timer.
* **Offline Mood Mix (`MoodMixEngine`):** 2D `(StyleFamily, Intensity)` scoring matrix across `ELECTRONIC`, `URBAN`, `POP`, `ROCK`, `ACOUSTIC`, `FILM`, and isolated islands (`KIDS`, `SPOKEN`, `CLASSICAL`, `SCHLAGER`); ID3v1 numeric genre decoding, multi-genre splitting, normalized album-series Jaccard matching, artist-only untagged fallback, skip-feedback penalties, and bounded `ConcurrentHashMap` caches on `Dispatchers.Default`.
* **Storage, Lyrics & Metadata:** Room + SQLite database (with non-destructive migrations), Scoped Storage (`DocumentsContract`) delta scanner preserving playlists/stats across rescans, `.lrc` parser + `USLT` reader + opt-in `LRCLib` client, HTTPS `OnlineMetadataClient`, direct `.mp3` ID3v2.3 writer, and `jaudiotagger` `.m4a`/`.flac`/`.ogg`/`.wav` tag writing.
* **Quality Checks:** JUnit 4 unit test suite, Android Lint, and automated GitHub Actions release builds.

</details>

---

## License

MIT License © 2026 LycosLane
