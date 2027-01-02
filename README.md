# GriffBoard

GriffBoard is an offline dictation app for Android 13 and later on ARM64 and x86_64. Keep your usual keyboard. A movable microphone appears above it when you focus a supported text field.

## Set up dictation

If you used the old GriffBoard keyboard, select another keyboard before upgrading. This version removes the custom keyboard. Compatible updates preserve downloaded models and your voice language. The new one-tap microphone starts off, even if you used the old floating shortcut.

1. Install the APK and open GriffBoard.
2. Tap **Choose voice model**.
3. Download **Base · English** for everyday English or **Base · Multilingual** for automatic language detection.
4. Tap **Use model**.
5. Allow microphone access.
6. Tap **Set up Accessibility**.
7. In Android Accessibility settings, open **Installed apps** or **Downloaded apps** and enable **GriffBoard Voice**.
8. Return to GriffBoard and turn on **Floating microphone**.

The Accessibility service connects to the active editor. It also has permission to retrieve screen contents, which Android requires before an app can find where a text box is. GriffBoard uses that access only for the position of the focused text box, and only while the microphone is available for that field. It never uses, stores or sends the text on your screen. No keyboard switch or separate overlay permission is required.

## Dictate

1. Tap the test field in GriffBoard or a text field in another app.
2. Tap the floating microphone and speak.
3. Tap **✓** to finish. Whisper transcribes the recording locally and inserts the result in the original field.

Drag the microphone up or down along the right edge. It stays there until the keyboard closes. Each time a keyboard opens, GriffBoard places the microphone just above it again. If the text box is in the way, the microphone sits above the box and moves up as the box grows. When the box fills most of the screen, or the app does not report it, the microphone stays by the keyboard. When you tap it, the microphone stretches into a capsule and **✓** takes its place. Ribbons of stardust flow through a dark galaxy and follow your voice. New words light up at the right and drift to the left. The ribbons rest almost flat while you are quiet. When you talk, they swell into tall waves and run faster. The ribbons rise and fall a little with your pitch. Each ribbon follows one kind of sound: violet to pink for the low body of your voice, blue for vowels, teal for crisp consonants, and gold for your whole voice. Each word throws a cloud of dust off the ribbons and lights up the galaxy behind it. The dust curls and spreads out as it drifts, and settles when you pause.

After you tap **✓**, your whole message moves into view and dims. It lights up from left to right as Whisper writes it. Whisper does not report exactly which word it is writing, so this is an estimate. Then the capsule closes into a checkmark when the text is inserted. Tap **×** to cancel at any time. There is no fixed recording limit. Longer recordings use more memory.

The mic stays hidden in password, number, date and phone fields, and when the on-screen keyboard closes. Switching fields or apps, moving the cursor, locking the phone or dismissing the keyboard cancels floating dictation. Custom editors may not expose an Android text connection.

## More shortcuts

Use **More shortcuts** to enable a Quick Settings tile, a notification or the **GriffBoard Voice** launcher shortcut. These optional shortcuts open a panel with **Record**, **Stop** and an explicit **Copy** action for apps that do not support insertion. Android shows foreground-service status while the panel is open. Closing the panel discards the transcript. Idle panels close after two minutes.

On supported Samsung phones, choose **Settings → Advanced features → Side button → Double press → Open app → GriffBoard Voice** after enabling the side-button shortcut. Android controls button availability.

## Develop

Open this repository in Android Studio and let Gradle sync. The project uses the existing Gradle 9.6.0 / Android Gradle Plugin 9.4.1 setup and Java 25 toolchain. Android SDK 37, NDK 28.2.13676358, and CMake 3.22.1 are pinned. Gradle can install the native tools when SDK licenses are accepted.

For terminal builds, set `JAVA_HOME` to a Java 25 installation. Android Studio's bundled JDK works. Set the SDK path through `local.properties` or `ANDROID_HOME`; keep machine paths out of tracked files.

```sh
task                         # Available tasks
task local:check             # Release script tests, JVM tests, Android lint, debug APK
task local:build             # Debug APK
task local:install           # Install on one connected device/emulator
task local:test:device       # Android instrumentation tests
task ai:install              # Install pinned shared agent guidance
task ai:generate             # Regenerate guidance after editing .apm/
task ai:check                # Validate guidance and installed package integrity
```

[Task](https://taskfile.dev) is optional: Android tasks wrap `./gradlew`. Agent tooling uses [APM](https://github.com/microsoft/apm) 0.28.0 or newer and [GriffinBoris/Agents v0.1.0](https://github.com/GriffinBoris/Agents/tree/v0.1.0). Commit `.apm/`, `apm.yml`, and `apm.lock.yaml`; generated harness output stays ignored.

The first native build downloads the pinned whisper.cpp source archive. Models download separately from the app and are never bundled in the APK or repository.

## Models and performance

| Model | Download | Use |
| --- | ---: | --- |
| Tiny English Q5 | 32 MB | Short notes and initial testing |
| Base English Q5 | 59 MB | Everyday English dictation |
| Base multilingual Q5 | 59 MB | Compact multilingual option |
| Small English Q5 | 190 MB | Larger English-only model |
| Small multilingual Q5 | 190 MB | Higher accuracy, more processing |
| Medium multilingual Q5 | 539 MB | Higher memory use and latency |
| Large v3 Turbo Q5 | 574 MB | Higher memory use; evaluate on your phone |

Download size is not runtime memory use. Begin with Base and compare accuracy and latency on your phone before moving up. The CPU runtime uses up to four threads and loads a model for each utterance, then frees it. Models stay in private app storage; removing the app removes its downloaded models.

Downloads use WorkManager and survive activity recreation. Interrupted or cancelled downloads restart from the beginning. Android can stop long-running background work, so use a reliable connection for larger models.

Model revisions, sizes, and checksums for Small multilingual, Medium, and Turbo follow [OpenTranscribe's catalog](https://github.com/GriffinBoris/OpenTranscribe/blob/main/apps/desktop/src-tauri/src/local_models/catalog.rs). Tiny, Base and Small English use the same pinned upstream Hugging Face repository. OpenTranscribe's S1 GGUF cleanup model is a separate text model and is not compatible with this speech runtime.

## Model selection

The current runtime loads [whisper.cpp GGML models](https://github.com/ggml-org/whisper.cpp/blob/master/models/README.md). The catalog includes [Large v3 Turbo](https://huggingface.co/openai/whisper-large-v3-turbo), and [Small English Q5](https://huggingface.co/ggerganov/whisper.cpp/blob/87cd18b47b941d2f65d09981dad23bb7d0481c77/ggml-small.en-q5_1.bin) provides an English-only step up in size from Base. The app transcribes after you finish speaking. It does not translate, stream partial text or run a separate rewriting model.

[Moonshine Streaming](https://github.com/moonshine-ai/moonshine/blob/main/docs/models/available-models.md) is worth evaluating for live partial results. [NVIDIA Parakeet TDT v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3) covers 25 European languages. Each needs a different inference implementation and phone benchmarks. Neither is in the download catalog.

## Repository notes

- [Architecture](docs/architecture.md)
- [Device verification](docs/testing.md)
- [Releases and signing](docs/releases.md)
- [Privacy](PRIVACY.md)
- [Third-party notices](app/src/main/assets/THIRD_PARTY_NOTICES.md)
