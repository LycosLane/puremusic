## PureMusic v0.3.1 - Party Mode (DJ Crossfade & BPM Match), Bluetooth Fix & Find Tab Parity

### What's Changed
* **Party Mode (Dual-Deck DJ Crossfade):** Added an optional Party Mode with an adjustable transition duration (`2s - 15s`, default `10s`) using a dual-deck equal-power crossfade curve so the next track overlaps smoothly while the current track fades out (compatible with Queue, Repeat X/All, and Personal Mood Mix).
* **Optional Soft BPM Matching:** When both tracks have `TBPM` tags within 12% (including half/double-time ratios), the incoming track starts tempo-matched without changing pitch and glides back to original playback speed after the transition.
* **Bluetooth / Car Audio Dropout Fix:** Prevented `EqualizerManager` from attaching native `Equalizer` effects when EQ is disabled, bypassed `FadeAudioProcessor` when no fade/silence effect is active, guarded against inaccurate VBR duration muting, added `onAudioSessionIdChanged` + transient error recovery in `PlaybackService`, and requested `POST_NOTIFICATIONS` on Android 13+.
* **Full v0.2.8 Parity:** Includes the unified Find tab (Artist, Album, Song, Genre with adaptive prefix & `0-9` buckets), live Personal Mood Mix preview, Repeat X previous wrap-around, and SAF folder operations.
