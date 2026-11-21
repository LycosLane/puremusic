## PureMusic v0.2.0 - Background Playback, Full-Screen Queue & Audio/Security Hardening

### What's Changed
* **Reliable Background Playback & Lockscreen Controls:** Bound `PlayerController` to `PlaybackService` (`MediaSessionService`) via `MediaController` with `WAKE_MODE_LOCAL`, audio focus management, and hardware/Bluetooth Next & Previous support.
* **Full-Screen Queue & Persistent Mini-Player:** Replaced the small queue bottom sheet with a dedicated full-screen Queue view and a persistent `MiniPlayerBar` across all library tabs and the Queue view.
* **Repeat All, Repeat X Highlighting & Shuffle Queue Fix:** Added `Repeat All` (finished tracks move to the end of the queue without removal), visual highlighting for the active `Repeat 5 / 10 / 20` loop window, and guaranteed visible upcoming order changes on `Shuffle Queue`.
* **Save Queue as New Playlist Workflow:** Added a compact save dialog with scope selection (all in queue, current & upcoming, next X upcoming, current session, played today, last X played), tap-to-prefill from existing playlists, and overwrite confirmation with track-loss protection.
* **Hierarchical Folder Navigation & Lists Overhaul:** Folders now navigate layer-by-layer by default (with a Settings switch for `Show All Subfolders`). `Lists` now highlights **My Playlists** (with track counts, detail view, rename, and delete confirmation) and moves Smart Playlists and the Similar Songs Generator into dedicated detail pages.
* **Audio, Tagging & Security Hardening:**
  * Wired `FadeAudioProcessor` and Intro/Outro-only silence skipping directly into `PlaybackService`, and switched speed/pitch shifting to software `SonicAudioProcessor` with decoupled seekbar scrubbing for stutter-free adjustments.
  * Fixed database rescanning to update existing tracks in-place without resetting track IDs, play history, or playlist memberships.
  * Hardened `DirectTagWriter` to guard `.mp3` files and preserve existing untouched ID3 frames (including embedded cover art `APIC` and lyrics `USLT`).
  * Added caller UID verification on `PlaybackService`, HTTPS/host validation and bounded stream limits on metadata downloads, and async `LruCache` cover art decoding.
