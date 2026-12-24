# Bandlap

Bandlap is an Android-only multitrack audio recording and editing app.

## Product scope

The first release is focused on the features explicitly requested:

- Microphone recording, live monitoring, multiple vocal takes and playback
- Vocal editing, noise reduction, vocal effects and pitch correction
- Multitrack sessions with voice, background music, bass/instrument tracks and sound effects
- Clip editing: trim, split, cut, copy, paste, move, duplicate, reverse (where supported), fades, alignment, pitch and time-stretch
- Track mute and volume controls
- Audio effects: reverb, delay, compressor, EQ, noise gate, distortion, chorus, AutoPitch and de-esser
- Final mastering: loudness optimization, EQ and compression
- Project sharing and cloud project storage/sync
- Export formats: MP3, WAV and audio-only MP4 (AAC audio stream)

No web app, desktop app or video editor is in scope.

## Android architecture

- **UI:** Kotlin + Jetpack Compose
- **Audio I/O:** Android native audio APIs with Oboe/AAudio low-latency engine evaluation
- **DSP:** Native C++ audio processing for real-time-safe effects; UI/business logic stays in Kotlin
- **Local project data:** Room database + app-private file storage
- **Cloud identity and project metadata:** Firebase (integration intentionally deferred)
- **Cloud audio assets:** Cloudflare R2 (activation and credentials intentionally deferred)
- **Source control:** GitHub
- **Research/QA assistance:** TinyFish

The audio engine must keep real-time processing off the UI thread, avoid allocations and blocking I/O in the audio callback, and support non-destructive clip editing.

## Delivery phases

1. Android foundation and architecture baseline
2. Audio engine spike: device input/output, monitoring, latency and lifecycle tests
3. Recording and multitrack timeline
4. Non-destructive clip editing and undo/redo
5. DSP effects and pitch correction
6. Mastering and MP3/WAV/audio-only MP4 export
7. Project sharing and cloud sync
8. Device QA, performance, privacy and release hardening

## Current status

- Android Compose application shell committed.
- First local voice recorder implemented with Android AudioRecord.
- Mono 44.1 kHz PCM16 takes are saved as WAV files in app-private storage.
- Last recorded WAV can be played through Android AudioTrack.
- Runtime microphone permission flow is included.
- GitHub Actions debug-build workflow added; a successful CI build has not yet been observed.

Not implemented yet: live input monitoring, waveform display, multitrack sessions, effects, pitch correction, editing, mastering, MP3/MP4 export, and cloud sync. These must not be represented as complete.

## Security

Never commit API tokens, signing keys, service-account JSON, passwords, or user recordings. Cloud credentials must remain server-side or in secure secret storage; they must never be embedded in the Android client.
