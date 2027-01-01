# Architecture

GriffBoard is a single Android 13+ app module. It has no keyboard service, backend or account system.

| Area | Responsibility |
| --- | --- |
| `settings/` | Dictation setup, test field, model selection, language and optional shortcuts |
| `dictation/DictationAccessibilityService` | Editor session, microphone foreground status and overlay ownership |
| `dictation/FloatingMicrophone` | Draggable field microphone, keyboard visibility and compact recording controls |
| `dictation/DictationPanel` | Manual recording and explicit Copy for other launch routes |
| `models/` | Immutable catalog, private storage and verified WorkManager downloads |
| `voice/VoiceController` | Recording, transcription, cancellation and cleanup |
| `voice/AudioCapture` | 16 kHz mono PCM capture, elapsed time, voice band levels and pitch |
| `voice/VoiceBands` | Splits speech into three pitch bands, scaled to the speaker and background noise |
| `voice/VoicePitch` | Finds how high the voice is, or that a sound has no pitch |
| `voice/VoiceTrail` | What the voice did since recording started: loudness, pitch and one beat per burst of speech. It holds no sound |
| `voice/PcmRecording` | In-memory PCM chunks and conversion for Whisper |
| `voice/VoiceWaveform` | Shows the latest words of the trail while recording, then the whole message with Whisper's progress |
| `voice/RibbonShader` | GPU shader for the ribbons, their dust and the galaxy, which fades to plain white or dark around the buttons |
| `voice/CloudNoise` | Noise functions and their random table for the galaxy |
| `voice/WhisperTranscriber` | Coroutine and JNI boundary, native job ownership |
| `cpp/` | Pinned whisper.cpp build and JNI adapter |

## Dictation lifecycle

The Accessibility service uses Android's `flagInputMethodEditor` alongside the selected keyboard. It declares `canRetrieveWindowContent` for one purpose: `TextBoxLocator` finds the bounds of the focused text box so the microphone does not cover it. Android has no narrower permission for this. The returned item also carries its text, which the code never reads. The service listens for layout changes only while the microphone is attached, and asks for bounds off the main thread because the other app answers the call. The service attaches a non-focusable overlay only to a supported editor with a selected model and microphone permission. Android supplies keyboard visibility and bounds through window insets. When the keyboard hides, the window stops accepting touches and disappears. It remains attached until the editor closes so it can receive the next visibility change. Each time the keyboard appears, the microphone returns to 56 dp above it, or 16 dp above the text box when the two would overlap. The capsule does not move while dictating. A drag applies only until that keyboard hides, because the next one may differ in height or belong to another app.

A mic tap captures the current editor connection and session generation. A non-focusable activity starts the microphone foreground service while the original editor keeps focus. The service checks the generation before recording and again before insertion. A field, cursor, app or lock change cancels the session. The keyboard and temporary Android System UI windows, such as the volume panel, can announce themselves while the editor still has focus. The service ignores window announcements from the selected keyboard and, while unlocked, non-full-screen System UI windows. Editor and keyboard visibility callbacks still cancel the session independently.

The Quick Settings tile, notification and launcher shortcut open a separate manual panel. It captures the connection on **Record**. The panel keeps its last transcript in memory for explicit copying until it closes or times out after two idle minutes. All shortcuts default off.

Both routes use one controller. Stopping releases the microphone before inference. An energy threshold rejects silence and very short clips. Inference runs on an IO dispatcher. Cancellation sets the native abort flag and cancels the coroutine. A second recording must wait for cleanup. The service stops foreground status after cleanup when the panel is closed.

While Whisper works, the native job counts the finished share of the audio and the pieces of text written after that. Whisper updates the share only once per 30 seconds of speech. `WhisperTranscriber` reads both numbers every 50 ms, and `VoiceTrail` lights one beat for each piece. The capsule's progress is therefore an estimate. When Whisper retries a part, its count restarts, but the capsule never moves back.

The native wrapper returns UTF-8 bytes rather than JNI modified UTF-8 strings, preserving multilingual transcripts. Contexts are freed after each utterance to release memory between recordings. Model caching and hardware acceleration are future optimizations requiring phone measurements.

## Model lifecycle

The app downloads only built-in HTTPS catalog URLs with immutable revisions. Each download writes a unique `.part` file, checks its byte count and SHA-256 digest, and atomically renames it into the model directory. Incomplete files are never selectable. Model choice is explicit and survives restarts. Selecting or deleting a model does not start inference.

The service and settings run in the same process. Downloads are independent WorkManager jobs; progress is observed through lifecycle-aware LiveData. Models and audio are excluded from cloud backup and device transfer.

## Build and automation

Gradle owns application identity, dependencies, compilation, tests, lint, and packaging. Task exposes concise `local:*`, `ai:*`, and `release:*` commands. `version.properties` is the single source of release version and Android version code.

CMake downloads whisper.cpp v1.9.4 with archive SHA-256 verification. It builds CPU-only ARM64 and x86_64 libraries with 16 KB page alignment. Native code is optimized in both debug and release APKs. There is no runtime download of executable code.

GitHub checks build and retain a debug APK. Tag-driven releases require a persistent Android signing key, validate the tag against `version.properties`, run verification, and publish a signed APK with checksums only after the draft release has every asset.
