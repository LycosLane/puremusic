# PureMusic

[![Platform: Android](https://img.shields.io/badge/Platform-Android%2010%2B-0078D6.svg)](https://github.com/LycosLane/puremusic)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Zero Telemetry](https://img.shields.io/badge/Telemetry-Zero-brightgreen.svg)]()
[![No Ads](https://img.shields.io/badge/Ads-None-success.svg)]()

> **A clean, privacy-first, open-source music player and personal mood mix engine for Android.**  
> High-speed Scoped SAF library scanning, background Media3 playback, offline Personal Mood Mix, 5-band Equalizer, non-destructive trim/fade, and direct MP3 ID3v2.3 tag writing. No account, no ads, and zero tracking.

---

## Key Features

### Navigation & Library Views
* **Now Playing & Persistent Mini-Player:** Always-accessible transport controls (Previous, Play/Pause, Next) across all tabs and views.
* **Full-Screen Queue Management:** Dedicated Queue screen with visible upcoming track shuffling, manual reordering, **Repeat X** (`Off / 5 / 10 / 20`) with visual loop-window highlighting, and **Repeat All** (appends finished songs to the end of the queue without removing entries).
* **Save Queue as New Playlist:** Compact save workflow with scope selection (all in queue, current & upcoming, next X upcoming, current session, played today, last X played), tap-to-prefill from existing playlists, and overwrite protection.
* **Explorer-Style Folder Browser:** Hierarchical layer-by-layer folder navigation with breadcrumbs and recursive folder playback, plus an optional flat all-subfolders view in Settings.
* **Artists, Albums & Lists:** Switch Artists between **Artist**, **Album Artist**, and **Composer** in a clean list view, toggle Grid/List thumbnails on Albums, and manage **My Playlists** alongside dedicated detail pages for **Smart Playlists** (*Top 12M*, *Recently Added*, *Forgotten Favorites*) and the **Similar Songs Generator**.
* **Privacy-First Scoped File Access:** Fast bulk `DocumentsContract` cursor scanning with delta fingerprinting and zero broad storage permissions.

### Personal Mood Mix & Smart Filters
* **Personal Mood Mix (Auto-Continue):** Offline recommendation engine with a **Familiar <-> Surprise Me** slider (powered by `PlayHistory`, skip count, genre clusters, and BPM) and a visual **Energy Flow** selector (**Ramp Up**, **Steady**, **Cool Down**).
* **Similar Songs Generator:** Modular filter for related genre clusters, BPM tolerance, and era/year ranges.

### Audio DSP, Equalizer & Metadata Tagging
* **Party Mode (DJ Crossfade & Soft BPM Match):** Dual-deck equal-power crossfade transitions (`2s - 15s`) with optional soft tempo matching based on `TBPM` tags.
* **Equalizer & Audio Effects:** 5-band EQ with presets, glitch-free software **Pitch Shift** (`-12` to `+12` semitones), fine **Speed** (`0.50x` to `2.00x`), and **Intro/Outro-Only Silence Skip**.
* **Non-Destructive Track Editing:** Per-track Start/End Trim and Fade-In/Fade-Out (`0-10s`) applied live in the PCM audio pipeline without altering original files.
* **Online Metadata Diff & Direct MP3 Tag Writing:** Search online metadata, compare field-by-field, and write approved tags and cover art directly back into `.mp3` ID3v2.3 tags while preserving untouched frames.
* **Pure Suite Standards:** Light/Dark themes with 6 accents (default **Violet**), English default UI with built-in German (`de`) switch, and JSON backup/restore.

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

## License

MIT License © 2026 LycosLane
