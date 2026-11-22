## PureMusic v0.3.3 - Mood Mix Performance & Smooth Slider Fix

### What's Changed
* **Eliminated UI Freezes on Large Libraries:** Moved Personal Mood Mix preview scoring off the main thread onto `Dispatchers.Default` in `PlayerController` with debounced slider (`80ms`) and preference (`200ms`) updates so dragging the `Similar <-> Surprise Me` slider stays responsive on 6,000+ track libraries.
* **Fast Cached Mood Mix Engine:** Pre-compiled all genre, artist, and album-token regular expressions once, added bounded memoization caches for ID3v1 decoding and genre profile lookups, precomputed current-track tokens once per mix run, and switched top-7 candidate selection to an `O(N * limit)` insertion pass.
* **Async Mood Mix Sheet Cover Loading:** Replaced synchronous `BitmapFactory.decodeFile` calls and synchronous Compose preview fallbacks in `NowPlayingScreen` with cached async `rememberCoverBitmap` loading and `LaunchedEffect`.
* **Previous v0.3.2 Highlights Included:** 2D `(StyleFamily, Intensity)` Mood Mix matrix, ID3v1 numeric genre decoding, multi-genre splitting, Goa/Breakbeat/Film consolidation, placeholder stopword filtering, artist-only untagged fallback, crackle-free smoothstep S-curve crossfade with mid-transition rewind, dual-cover crossfade animation, and collapsible Equalizer bands.
