# PureMusic

[![Platform: Android](https://img.shields.io/badge/Platform-Android%2010%2B-0078D6.svg)](https://github.com/LycosLane/puremusic)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Zero Telemetry](https://img.shields.io/badge/Telemetry-Zero-brightgreen.svg)]()
[![No Ads](https://img.shields.io/badge/Ads-None-success.svg)]()

> **A clean, privacy-first, open-source music player & personal mood mix engine for Android.**  
> High-speed local library scanning, offline Personal Mood Mix, 5-band Equalizer, non-destructive trim/fade, and direct ID3/Vorbis/MP4 tag writing. No account, no ads, and zero tracking.

---

## Key Features

### Navigation & Library Views
* **Dedicated Now Playing Panel:** Bottom-navigation access to your current track with large artwork, playback controls, Loop (`Off` / `All` / `Track`), and dual Shuffle modes (**Dynamic Shuffle** & reorderable **Shuffle Queue**).
* **Calm Explorer-Style Folder Browser:** Uniform, clutter-free folder rows with breadcrumbs and direct folder playback.
* **Artists, Albums & Role Switcher:** Switch Artists between **Artist**, **Album Artist**, and **Composer**, and toggle Grid/List views across Artists and Albums.
* **High-Speed File Access:** Direct filesystem scanning (`StorageManager` + `MANAGE_EXTERNAL_STORAGE`) with SAF fallback and Room delta scanning for 100,000+ track libraries.

### Personal Mood Mix & Smart Filters
* **Personal Mood Mix (Auto-Continue):** Offline recommendation engine with a **Familiar ↔ Surprise Me** slider (powered by `PlayHistory`, skip count, genre clusters, and BPM) and a visual **Energy Flow** selector (**Ramp Up ◢**, **Steady ▬**, **Cool Down ◣**).
* **Play History & Smart Playlists:** Event-based tracking for *Most Played (Last 12 Months)*, *Recently Added*, and *Forgotten Favorites*.
* **Similar Songs Filter:** Modular checkbox filter for related genre clusters, BPM tolerance, and era/date ranges.

### Audio DSP, Equalizer & Metadata Tagging
* **Equalizer & Audio Effects:** 5-band EQ with presets, independent **Pitch Shift** (`-12` to `+12` semitones), fine **Speed** (`0.50x`–`3.00x`), and **Intro/Outro-Only Silence Skip**.
* **Non-Destructive Track Editing:** Per-track Start/End Trim and Fade-In/Fade-Out (`0–10s`) applied live without touching original files.
* **Online Metadata Diff & Direct Tag Writing:** Search online metadata, compare field-by-field, and write approved tags & cover art directly back into `.mp3`, `.flac`, `.m4a`, `.ogg`, and `.opus` files.
* **Pure Suite Standards:** Symmetric **Global → Folder/Album/Playlist → Track** settings inheritance, Light/Dark themes with 6 accents (default **Violet**), English default UI with built-in German (`de`) switch, and JSON backup/restore.
