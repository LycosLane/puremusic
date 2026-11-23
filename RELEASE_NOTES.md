## PureMusic v0.3.9 - Pitch & Speed Audio Stability Fix

### What's Changed
* **Prevent Audio Silence During Pitch/Speed Dragging:** Pitch and Playback Speed sliders in the Now Playing Audio Effects sheet now update smoothly on-screen while dragging and only apply `PlaybackParameters` on release (`onValueChangeFinished`), preventing rapid IPC updates from stalling `SonicAudioProcessor` / `DefaultAudioSink`.
* **One-Tap Pitch/Speed & Audio Engine Reset:** Added `Reset` (when pitch or speed is non-default) and `Reset Audio` buttons in the Audio Effects sheet, backed by `PlaybackService.ACTION_RESET_AUDIO_ENGINE` to cleanly rebuild the active `ExoPlayer` deck and recover audio output without restarting the app.
