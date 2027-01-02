---
name: project-architecture
description: Apply GriffBoard architecture when working on the Android dictation app, settings, local Whisper runtime, model downloads, build tooling, or device verification.
---

# GriffBoard Architecture

## Scope

GriffBoard is a single-module Kotlin Android dictation app with local Whisper inference. Keep ordinary Android APIs and small feature classes; do not add dependency injection frameworks or a backend.

## Repository Map

- `app/src/main/java/com/griffinboris/griffboard/voice/`: microphone ownership and JNI inference.
- `app/src/main/java/com/griffinboris/griffboard/dictation/`: Android 13+ field microphone and optional shortcuts, accessibility editor connection, and floating dictation panel.
- `app/src/main/java/com/griffinboris/griffboard/models/`: pinned model catalog and atomic verified downloads.
- `app/src/main/java/com/griffinboris/griffboard/settings/`: launcher, onboarding, and model management.
- `app/src/main/cpp/`: small JNI adapter and pinned upstream whisper.cpp build.
- `tasks/`: Task wrappers following GriffLab's `local:*` convention and current Agents `ai:*` template.
- `docs/`: architecture, device verification, and implementation status.

## Local Conventions

- Use Material components for settings and native views for the overlay. Support light and dark system appearance.
- Keep recording and inference off the main thread. Android owns the selected keyboard. Do not register a custom keyboard.
- Native inference is serialized. Cancellation must reach whisper.cpp, and native contexts must be freed after use.
- Standalone dictation uses an explicitly enabled Accessibility input method. Use screen-content retrieval only for the bounds of the focused text box in `TextBoxLocator`. Never read, store, or log the text of any item, and keep the README, setup dialog, and service description accurate if this access changes. All shortcut preferences default off. Keep overlays non-focusable and start microphone foreground status through a visible activity. Capture the editor connection on the mic or Record tap, before any activity handoff; field, cursor, app, and lock changes invalidate the session. Copy is explicit. Closing the panel clears transcripts and stops foreground status after microphone cleanup. Share the model store, voice controller, and waveform between both paths.
- Recording has no fixed duration cutoff. Keep PCM in memory and report captured duration and three voice band levels on the controller's coroutine context. Also report the pitch, or 0 when a sound has none. `VoiceTrail` keeps them for the picture: left to right is time, and the newest sound is at the right. Three ribbons each follow one band (below 400 Hz, 400 to 3000 Hz, above 3000 Hz), and a fourth follows all three together. The loudness of each word sets the brightness and how much dust it throws off, mostly the loudness of the surrounding second sets the wave height, and pitch moves the ribbons up or down a little. Talking also makes the waves run faster. Do not let single syllables set the wave height or speed, because that draws jagged peaks and jerky waves. Judge changes at phone level, not with the test recording at full volume: Android asks phones to record 90 dB at a level of 0.076, so ordinary speech is about 0.002 to 0.008, and `jfk.wav` is about 0.14. Keep the dust away from the timer, and check its contrast after any change to the dust or the galaxy. While Whisper works, the whole message shows its progress. Stop animations when the view detaches.
- Models use whisper.cpp GGML `.bin` format. GGUF cleanup models from OpenTranscribe are a separate runtime and must not appear as speech models.
- Download catalog URLs use immutable Hugging Face revisions and SHA-256 digests. Publish a model only after size and digest checks. Partial downloads must never be selectable.
- Support Android 13+ and package ARM64 for phones plus x86_64 for testing. Keep upstream C++ pinned and unmodified; pin NDK and CMake in Gradle.
- A build proves packaging, not microphone quality or Galaxy latency. Record physical-device checks separately from automated results.

## Completion Checklist

- Test editor session isolation, model integrity, and resource cleanup when changing those boundaries.
- Run the project checks and document any device-only gaps.
- Update this authored guidance when a verified architectural decision changes.

## Verified Android Behaviors

- Keep the mic window attached while an eligible editor has focus. When the keyboard hides, make the overlay transparent and non-touchable. An invisible root missed keyboard inset updates on the API 36 emulator.
- The ribbon is an AGSL `RuntimeShader`, which draws only on a hardware canvas. Skip software canvases: Android can draw one last software frame after `removeView`, and the shader throws there. Tests must read the ribbon back with `PixelCopy`. Shaders cannot index a uniform array with a computed index, so pass longer data as a small opaque bitmap and read it at exact texel centers.
- The galaxy is dark in both themes, so the timer uses light ink with a soft dark shadow. Around the flat blue button and the plain **×**, the galaxy fades to plain white in light mode and plain dark in dark mode, in a curve that wraps around each button. Buttons are not light sources. Check timer contrast over many moments, because the clouds move behind it.
- Whisper's progress callback can report more than 100 percent for a short last part, and its piece count restarts when it retries. Clamp the first and never move the picture back for the second.
- Never compute shader randomness from a formula such as `fract(sin(seed) * 43758.5)`. Phone GPUs round it differently for neighboring cells, and the clouds break up into square blocks. Emulators do not show the defect. Read random values from the table in `CloudNoise`, at exact texel centers.
- Web pages report the whole page as focused, so search inside it for the focused text box. Disable the accessibility cache: it goes stale while the service is not listening for layout events.
- Place the mic fresh each time the keyboard appears. A drag lasts only until that keyboard hides; a saved height carried one drag into every keyboard and app.
- Resize an animated overlay window once per transition and move the capsule inside it. Shrink the window when the animation settles, because its transparent area blocks touches. On Android 14+, call `setCanPlayMoveAnimation(false)`; otherwise a right-anchored window slides from its old left edge after each resize.
- Ignore delayed window events from before the tap and events from the current keyboard. Gboard can announce its window during foreground startup while the original editor still has focus.

- Apply system/IME insets to the settings root container so the ScrollView's viewport shrinks around the focused test field. Padding only the ScrollView can leave the editor behind the keyboard.
- Keep native code optimized in debug builds; otherwise a sideloaded debug APK gives misleading Whisper latency.
- Release versions live in `version.properties`. Releases require a persistent signing identity from environment secrets and must never fall back to an ephemeral debug signature.
