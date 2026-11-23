## PureMusic v0.3.8 - Smarter Find, Multi-Select to Playlist & Non-Disruptive Queueing

### What's Changed
* **Direct Results List & Album Covers in Find:** Automatically switches from letter-bucket drill-down to a full scrollable list with album/track artwork and subtitles when typing 2+ search characters, when 35 or fewer matches remain, or when only 1-2 prefix buckets are left. Also expanded preview chip counts in drill-down mode.
* **Find Multi-Select & Batch Actions:** Long-press any entry (or tap the checklist toggle) to select multiple albums, artists, songs, or genres at once, with `Select all` / `Clear` and bottom actions to append all selected tracks to the queue (`+ Queue`) or add them to a new or existing playlist (`+ Playlist`, deduplicated).
* **Persistent Find State Across Navigation:** Preserves the active category, search query, prefix drill-down, opened detail entry, and multi-selection in `PureMusicViewModel` across tab and screen switches until the app is closed.
* **Append to Queue Without Leaving Your Screen:** Queueing via `PlaylistActionBar` (`+ Queue`, `+ Repeat`, `+ Shuffle`) now appends tracks to the queue and shows a confirmation snackbar while keeping you on the current screen instead of jumping to Now Playing.
