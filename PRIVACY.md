# Privacy

GriffBoard runs Whisper on your device. It does not upload audio or text, require an account, include analytics, or keep a dictation history.

You enable GriffBoard Voice in Android Accessibility settings. It uses the editor connection, field type, selection changes and app-change events to show the microphone and prevent insertion into a different field. It does not request screen contents or keep editor or app history. GriffBoard leaves your keyboard selected.

The floating microphone and all other shortcuts start off. Recording begins only when you tap the microphone or **Record**. Password fields block dictation. Opening a text field alone never records audio.

Audio stays in memory until transcription or cancellation. The floating microphone inserts the result into the original field and discards it. The receiving app controls the text after insertion. Changing editors, moving the cursor, switching apps or locking the screen cancels dictation. Hiding the keyboard also cancels floating dictation.

The optional shortcut panel keeps its latest transcript in memory until it closes. It closes after two minutes of inactivity. Only **Copy** sends the transcript to the Android clipboard.

Internet access is used only for requested model downloads from Hugging Face and its download infrastructure. These services receive normal request metadata, including the device's IP address. GriffBoard checks the size and SHA-256 digest before making a model available.

Models, microphone position and preferences stay in private app storage. App backup and transfer are disabled. Remove a model from **Voice models** or uninstall GriffBoard to remove its data.
