# Bandlap Android Architecture

## Application layers

1. **Presentation** — Jetpack Compose screens and UI state.
2. **Domain** — session, track, clip, transport and export use cases.
3. **Data** — Room metadata database and app-private audio files.
4. **Audio engine** — native audio I/O and DSP, isolated from UI lifecycle.

## Audio engine constraints

- Audio callback must not perform disk/network I/O, wait on locks, or allocate memory.
- Recording and playback must use explicit audio-thread ownership and bounded buffers.
- UI communicates with the engine through thread-safe commands and observable state.
- Clip edits are non-destructive; source audio remains intact until export/cleanup policy permits removal.
- Live monitoring latency and device compatibility must be measured on physical Android devices.

## Initial technical choices

- Kotlin and Jetpack Compose for Android UI.
- Oboe/AAudio evaluation for low-latency input/output.
- C++ for real-time DSP where required.
- Room for project/session metadata.
- App-private files for local audio assets.
- Firebase and Cloudflare R2 integration are deferred until the app's local project model and storage lifecycle are established.

## Export requirements

- WAV: PCM audio output.
- MP3: encoded audio output.
- MP4: audio-only MP4 container with AAC audio; no video editing or video features.
