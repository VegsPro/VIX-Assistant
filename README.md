# VIX Assistant

## VIX Assistant 0.4.0

The offline Android assistant is addressed as **«Векс»**.

### Included
- Russian on-device speech recognition only; no cloud speech fallback.
- Natural wake prefix parsing for «Векс», «Привет, Векс» and «Эй, Векс».
- Optional experimental background wake listener using Android's on-device recognizer and a microphone foreground service. Enable or disable it from the main screen.
- Free-form text commands: the input field accepts the command directly. You do not need to type «Векс» into it.
- Local Russian text-to-speech responses when the device has a compatible installed Russian voice.
- Launch Telegram, YouTube, Chrome, Spotify and WhatsApp (when installed).
- Open Android settings, Wi-Fi, Bluetooth and camera.
- Toggle flashlight (camera permission required), adjust media volume, read date/time and open a system timer.
- Layout respects system status/navigation bar insets to prevent the system bars covering the interface.

### Limitations
- Background wake listening is experimental, not a dedicated low-power keyword spotter. It repeatedly opens short on-device speech-recognition sessions, can use noticeable battery, and depends on Android 12+ on-device Russian recognition.
- When the background listener hears «Векс», it posts a notification with the recognized utterance. Tap it to return to VIX and process the command. This is not yet a fully hands-free continuous conversation.
- Offline speech recognition requires Android's on-device recognition service and downloaded Russian offline language data. The app does not fall back to a cloud recognizer.
- Spoken responses depend on an installed local Russian TTS voice. If absent, text responses still work.
- «Включи музыку» opens an installed music app; playback itself depends on that app.
- The command engine is deterministic and local, not a general offline LLM. Unsupported requests are reported honestly.
- Android permissions and OS restrictions remain in force.

### Build
Open in Android Studio and run the `app` configuration. Gradle 8.9, Android Gradle Plugin 8.7.3, Kotlin 2.0.21.
