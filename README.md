# VIX Assistant

VIX Assistant is an Android-first personal assistant. Its spoken wake phrase is **«Векс»**.

## VEX 0.2.0 offline MVP

This first usable build is designed to work without an internet connection:
- On-device Android speech recognition only. It does not fall back to a cloud recognizer.
- Local command parsing and Android intents.
- Launch Telegram, YouTube, Chrome, Spotify and WhatsApp (when installed).
- Open Android settings, Wi-Fi settings, Bluetooth settings and the camera.
- Toggle the flashlight (after camera permission), adjust media volume, show date/time and open a system timer.
- Text command input when speech recognition is unavailable.

Say a full phrase after tapping the Говорить button, for example: «Векс, открой Telegram». The wake phrase parser also accepts «Привет, Векс» and «Эй, Векс».

### Important limitations of this first build

- The microphone is started by tapping the button. Always-on background wake-word detection for «Векс» is not included yet.
- Offline speech recognition depends on the device having a compatible on-device recognizer and Russian offline language data installed. If unavailable, voice recognition reports that state and does not send audio to a cloud service.
- «Включи музыку» opens an installed music app. Starting playback automatically depends on the target app and is not guaranteed in this MVP.
- The command engine is deterministic and local, not a general offline LLM. Unsupported requests are reported instead of being guessed.
- Android permissions and OS restrictions remain in force.

## Build

Open the project in Android Studio (Hedgehog or newer) and run the app configuration.
The project uses Gradle 8.9, Android Gradle Plugin 8.7.3 and Kotlin 2.0.21.
