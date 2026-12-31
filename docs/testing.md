# Verification

## Automated checks

Run `task local:check` for the release-script checks, JVM tests, Android lint and the universal debug APK. The JVM suite covers model integrity and pins, field classification, recording progress, silence rejection, editor isolation, failure recovery and cancellation.

For an Android 13+ test device or emulator with an on-screen keyboard and audio enabled, use these steps.

1. Install the debug APK with `task local:install` on the selected test device.
2. In GriffBoard, download and select **Tiny · English**.
3. Keep Gboard, Samsung Keyboard or another standard keyboard selected.
4. Run `task local:test:device`.

The device suite temporarily enables GriffBoard Voice and restores the previous Accessibility setting. Use a test device where microphone and notification permission changes are appropriate. The long microphone test records for 31 seconds, then checks cancellation and restart. An emulator started with `-no-audio` cannot supply the samples it needs.

The field microphone tests check keyboard visibility, one-tap recording, cancel, field changes, password exclusion and foreground-service cleanup. The insertion test supplies the test APK's public-domain speech fixture through the recorder interface. It exercises the actual Done button, Whisper inference and Android editor connection. The suite also checks composing text, stale connections, waveform animation, the manual panel and its three launch routes.

Recording tests that require a selected model skip without one. The insertion test requires Tiny English selected. The native fixture test requires Tiny English installed. Check the report for skipped tests.

## Physical phone checklist

- Try portrait, landscape, large text, light and dark themes, and the keyboard you use every day.
- Focus a messaging field and drag the mic diagonally. Check that it moves vertically along the right edge and stays there while the keyboard is open. Close and reopen the keyboard, then try another app. The mic should return to just above the keyboard each time.
- In a chat app with a button row under the message box, check that the mic sits above the box and moves up as the message grows. Check a web page in Chrome and a full-screen note too.
- Drag the mic down to the keyboard, then change the docked keyboard height. With enough room, the mic and recording bar should leave 56 dp above the keyboard for an app toolbar.
- Check that the mic stays hidden in phone, number, date and password fields.
- Record a sentence and tap the checkmark. Confirm the original field receives the text only once.
- Press a volume key while recording. Confirm the timer keeps advancing while the volume panel appears and disappears. Switch to another field and confirm dictation stops with an explanation.
- Cancel recording and transcription separately. Switch fields, move the cursor, switch apps and lock the phone during each operation.
- Try a recording longer than 30 seconds. Check that the timer and **×** stay readable over the moving sky in light and dark mode. Hum to move the violet ribbon, hold “ah” for blue and “sss” for teal. The gold ribbon should follow any sound. All four should flatten in pauses, including with a fan or traffic nearby. Tap **✓** and check that the ribbons keep moving, the timer disappears and **×** can still cancel.
- Check that **✓** appears where the mic was, and that the capsule closes into a checkmark after the text is inserted.
- With touch vibration on, check for a light vibration on the mic, a firmer one on **✓**, and a distinct one when dictation stops unexpectedly.
- Test the shortcut panel, including explicit Copy in an unsupported editor and the Samsung side-button assignment.
- Deny and restore microphone and Accessibility access. Confirm that disabling the floating microphone leaves the optional shortcuts available.
- Cancel and retry a download. Select a model and switch to airplane mode before dictating.
- Compare English Base, English Small and Turbo with the same phrases. Measure latency, memory, battery and temperature on the target phone.

## Standalone dictation results

For the 0.5.8 sky and fourth ribbon, JVM tests and Android lint passed. The full device suite ran once in each theme on the Android 16 emulator with a placeholder model. The two tests that need Tiny English were skipped. Each run had one failure, in a different test, and each test passed in the other run. The panel test read its message once before the panel had updated; it failed at the same line on 0.5.7 in two of nine runs. The capsule test timed out while it waited for the keyboard to open. Both tests then passed nine times in a row on 0.5.8. Frame-by-frame video exposed a blank capsule at the start and end of the light animation; the sky now appears with the capsule. Contrast was measured on the median pixel behind each control, over 150 simulated moments per theme and state. The typical contrast was at least 6.9:1 for **×** and 10:1 for the timer. At the weakest moment it was 4.3:1 for **×** and 5.4:1 for the timer. Median frame time matched 0.5.7 on the emulator (18 ms). Smoothness and battery use on a phone, a live voice and real transcription were not checked.

For 0.5.7 text box placement, the Android 16 emulator reproduced the mic covering a message box that has a button row under it. After the change, the mic cleared the box in a Chrome page and in the Contacts form in all seven openings, and moved up as a message in Chrome grew. A new device test covers a growing box and one that fills the screen; it passed three times in a row. All 13 device tests ran: 11 passed and the two that need Tiny English were skipped. Installing a build with screen access over one without it left the service enabled. Samsung Keyboard and other chat apps were not checked.

For the 0.5.7 shader ribbons, JVM tests, Android lint, and all device tests that need no model passed on the Android 16 emulator. The two that need Tiny English were skipped. The ribbon test passed three times in each theme, and the capsule test passed in dark mode and with animations off. The field-change test exposed a crash when Android drew one last software frame of a closing window; the ribbon now skips that frame, and the test passed three times in a row. Median GPU time per frame matched the previous ribbons on the emulator (18 ms). Smoothness and battery use on a phone were not checked.

For 0.5.6 fresh placement, the Android 16 emulator reproduced the old behavior: one drag saved a height that every later keyboard reused. After the change, the mic returned to 147 pixels (56 dp) above Gboard when the keyboard reopened after two different drags, when another app opened its keyboard, and in landscape. JVM tests and Android lint passed. Of the 12 device tests, 10 passed and the two that need Tiny English were skipped. Samsung Keyboard and floating keyboards were not checked.

For the 0.5.5 voice-band ribbons, 23 JVM tests and Android lint passed. The unit tests use pure tones, silence, and steady hiss to check that each ribbon follows its own pitch range. On the Android 16 emulator, the ribbon test passed three times in a row, and the capsule test passed in dark mode and with animations off. The remaining device tests passed with a placeholder model, except the two that need Tiny English, which were skipped. Recorded speech played through the dictation service moved the ribbons separately and flattened them in pauses. A live voice through a phone microphone, real transcription, and Samsung Keyboard were not checked for this change.

For 0.5.4, a screen recording on the Android 16 emulator exposed three animation defects, which were fixed: the window slid from its old left edge after a resize, the controls overlapped as the capsule opened, and the closing spring clipped the button. The capsule test then passed four consecutive runs in each theme, and once with system animations off. It checks that **✓** and the mic share the same position, and that the window shrinks to the capsule in every state. The 20 JVM tests and the eight device tests that need no model passed. The field microphone and panel tests also passed with real microphone capture, using a zero-filled placeholder in place of a downloaded model. Two tests that require Tiny English were skipped, so this run did not test real transcription or the insertion checkmark after a real dictation. Android 13 has no public option to disable the window slide and was not tested.

For 0.5.3, the Android 16 emulator showed the recording and loading controls in light and dark mode with synthetic waveform data. The tests checked bar height, motion through pauses, cancellation, and a diagonal drag that moved the mic vertically while keeping its right margin. The 20 JVM tests and eight device tests passed. Four device tests require a downloaded model and were skipped. This run did not test real transcription.

For 0.5.2, the placement test started with a saved gap of zero and checked both controls against a 48 dp toolbar area. It failed on 0.5.1 and passed on 0.5.2. On the Android 16 emulator, resizing Gboard by 343 pixels kept the gap at 147 pixels (56 dp). This checks docked keyboards. A detached keyboard can report a zero bottom inset.

For 0.5.1, opening the volume panel reproduced an unexpected cancellation on 0.5.0. After an in-place upgrade on the Android 16 ARM64 emulator, Tiny English and the floating mic setting were preserved. Recording continued through the volume panel and stopped with an explanation on an app switch. All 11 device tests passed offline in a single instrumentation run, including fixture insertion after a simulated System UI event. The Galaxy S26 Ultra still needs a physical check.

The Android 16 ARM64 emulator ran all 11 instrumentation tests with Gboard and Tiny English selected. All passed with airplane mode on and Wi-Fi off. The insertion test used the bundled speech fixture. The microphone test separately checked recording beyond 30 seconds and restart. Manual checks covered the mic and recording controls in Android Settings search, dragging the mic, and hiding it when the keyboard closes. The 20 JVM tests, debug and release lint, APK signature, and 16 KB alignment checks passed.

Physical-phone accuracy and latency, Samsung button mapping, and Android 13 behavior still need device checks.

## Earlier keyboard releases

The results below apply to the previous keyboard builds. They do not establish coverage for the standalone app.


- Optional voice shortcuts: twenty-six JVM tests passed. All existing device tests passed across runs, and four new API 36 ARM64 tests passed with Gboard selected. The new tests exercised the actual floating button, notification tap, Quick Settings tile, and launcher alias; they verified direct insertion and composing-text preservation, rejection of a stale editor connection, field-change cancellation, restart, and foreground notification removal. The first broad run passed 20 of 21 tests; the long microphone test timed out with emulator audio disabled and passed after enabling emulator audio. Initial shortcut UI-test failures were corrected by traversing notification nodes and restoring the notification shade between tests. Debug/release lint and signed packaging passed. Samsung hardware-button mapping, Android 13-specific behavior, unsupported app editors, and physical-device audio/latency remain device checks.

See the implementation status below for the checks performed during setup. Physical-device performance remains unverified until a phone is connected.

- v0.2.0 release preparation: `task local:check` passed, and all ten emulator instrumentation tests passed on API 36 ARM64. Guidance validation and all ten package-integrity checks passed.
- v0.3.0 release preparation: twenty-four JVM tests and all sixteen API 36 ARM64 emulator tests passed, including Tiny English transcription and microphone stop/cancellation. Debug/release lint, signed release packaging, release-script checks, guidance validation, and package-integrity checks passed. Visually checked the shorter, smoothed waveform using synthetic sample peaks and the adjusted numeral text size. Physical-device performance remains unverified.
- Dictionary correction and transcription pulse: twenty-six JVM tests and twelve focused emulator tests passed. Covered single-edit correction, frequency ambiguity, valid-word preservation, case/identifier exclusions, and dismissal/undo with the bundled dictionary. Confirmed `keyboarf` previews `keyboard` and Space accepts it in the actual IME. Verified visible waveform animation during transcription and restoration when transcription ends. Debug/release lint, builds, release-script checks, and guidance checks passed. Recording-waveform previews use synthetic peaks; physical-phone behavior still needs verification.
- Toolbar spacing and auto-correct: twenty-three JVM tests and eight focused emulator tests passed, plus debug/release lint and builds. Tested conservative typo rules, case and identifier exclusions, correction/undo with punctuation and surrounding text, selection and mid-word exclusions, stale cursor/context rejection, partial extracted-text offsets, and the tappable Undo chip. Manually confirmed Space acceptance, chip undo, and immediate Backspace undo in the actual IME. Checked smaller toolbar visuals and 12 dp of additional bottom separation on the emulator; Samsung navigation spacing still needs a physical-device check.
- Correction preview: twenty-three JVM tests and ten focused emulator tests passed. The preview has separate Accept and Dismiss controls; dismissal preserves that word occurrence without suppressing later corrections. Verified Space acceptance, X dismissal, and Enter acceptance in the actual IME. Toolbar backgrounds use the same 4 dp horizontal gaps as the keyboard keys, with a separately padded X control. Debug/release lint and builds passed.
- Number keys and waveform bars: twenty-four JVM tests and ten focused emulator tests passed, along with `task local:check`, release lint, and the signed release build. Visually checked the suggestion-only preview and matching number/letter key dimensions in the actual IME. The waveform groups real signed sample peaks into rounded bars with gaps; its visual check used synthetic samples. Empty, silent, and below-threshold audio bypass transcription, and whitespace-only transcripts never reach text insertion. The preview APK passed signature and 16 KB ZIP alignment checks.

- Android API 36 ARM64 emulator: five instrumentation tests passed, including actual Tiny English transcription of the JFK fixture. The inference test was confirmed to execute without skipping.
- Recording update: eighteen JVM tests and seven emulator instrumentation tests passed, including capture beyond 30 seconds, microphone cancellation/restart, voice controls, and actual Tiny English transcription. The real keyboard showed recording at 32 seconds; waveform previews were visually checked using synthetic levels.
- Typing and waveform update: twenty-two JVM tests and nine emulator tests passed. Two-finger input survived automatic Shift changes, punctuation capitalized the next letter, and a suggestion replaced a word without changing adjacent punctuation. The waveform overlay retained the typing keyboard's height. The actual IME displayed English completions for `hel`, and tapping `hello` inserted `hello `.
- Two-page symbols: visually compared both pages with the supplied references. Checked page switching, math and currency entry, deletion, and returning to letters with ABC. Unit tests, Android lint, and debug/release builds passed.
- UI polish: twenty-two JVM tests, debug/release lint, and three focused emulator UI tests passed. Checked compact setup, preferences, model action priority, dark/light typing, 130% text, landscape, and visible no-speech feedback. Added a regression assertion that voice errors override suggestions and suggestions return after clearing the message. Verified dark navigation icons on the light IME. Recording/transcription screenshots from the UI test use synthetic waveform samples; actual silent recording confirmed the error flow. TalkBack gestures and physical-device typing remain unverified.
- Shift and Delete icons: twenty-two JVM tests and four focused emulator UI tests passed, plus debug/release lint and builds. Checked one-letter Shift, a second tap for caps lock, persistence across letters and punctuation, explicit return to lowercase despite automatic capitalization, editor reset, and Delete using the new icon. The overlapping-touch regression still passes.
- Android lint passed with warnings treated as errors; dependency-update notices are excluded because toolchain upgrades are reviewed explicitly.
- Release scripts: version/tag mismatch, invalid versions, non-increasing Android codes, dirty checkouts, annotated tag creation, and duplicate-tag rejection passed in a disposable Git fixture.
- APM: local guidance validation and all ten package-integrity checks passed.
- Workflow YAML: actionlint passed.
- Manual emulator checks: setup, model selection, on-screen typing, microphone start/stop, light/dark settings, and gesture-navigation spacing.
- Downloaded Base English through the app's WorkManager flow and independently verified the installed SHA-256 digest. Selected it and confirmed the keyboard used that selection.
- Built and linted a release APK with a disposable verification key. Android's APK signature verifier and 16 KB ZIP alignment check passed. This does not configure a production signing identity or publish a release.
