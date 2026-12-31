# VIX Assistant

## VIX Assistant 0.18.0

The offline Android assistant is addressed as **«Векс»**.

### Included
- Selectable speech-to-text: lightweight Android Russian recognition (offline preference), downloadable Parakeet TDT v3 and Nemotron multilingual models, plus optional OpenAI-compatible cloud STT. Cloud STT is off by default.
- Natural wake prefix parsing for «Векс», «Привет, Векс» and «Эй, Векс».
- Optional experimental background wake listener using Android's on-device recognizer and a microphone foreground service. Enable or disable it from the main screen.
- Free-form text commands: the input field accepts the command directly. You do not need to type «Векс» into it.
- Local Russian text-to-speech responses when the device has a compatible installed Russian voice.
- Independent voice controls below the command field: continuous dialogue, background wake phrase, user interruption of VIX speech, sound cues, and spoken responses. Their enabled/disabled states are persisted.
- Foreground spoken responses can be interrupted by a new recognized utterance; when VIX starts speaking, it cancels any current listening session so its response takes priority.
- Agent execution core with registered tools, step progress, bounded plans, cancellation between tool steps, approval prompts and post-action checks.
- Persistent command scenarios: create and edit chains in Settings or dictate them with «Запиши новый сценарий …», then execute them with «Запусти сценарий …». Steps run sequentially, support timed pauses and stop on unsupported steps.
- Animated Android permission sheet for missing microphone, camera, Accessibility and Notification Access permissions. After a special access is enabled, VIX automatically retries the pending command.
- Unified dark blue gradient background across all screens, with fully opaque dark panels and subtle light outlines. All glass and refraction effects have been removed. Profile name and avatar are edited in a separate dialog. The profile screen has a dedicated settings button at the upper left and general settings at the upper right. The supplied VIX mascot is used as the adaptive launcher icon with a legacy fallback for older launchers.
- Local conversation memory with a clear-memory control. Voice-recognized user turns and assistant replies can be saved into the active text chat; this can be disabled in Privacy settings. When a cloud model is selected, recent context is sent to that provider.
- Completed action traces are kept in conversation memory so the planner can use recent actions when the user asks to undo or reverse a change.
- OpenRouter API-key setup can be opened in an embedded in-app browser from model settings.
- Model providers: OpenRouter, OpenAI, Grok, Gemini and OpenAI-compatible Ollama. API keys are encrypted with Android Keystore.
- User-selected document workspace through Android Storage Access Framework. VIX can list, read and write text files up to 1 MB and verifies writes.
- Optional Termux command bridge through the official RUN_COMMAND intent. Each command requires explicit approval and returns stdout/stderr/exit status when supported.
- Optional notification history reader after the user enables Android Notification Access. It stores a bounded local history.
- Media play/pause/next/previous controls through active media sessions, also gated by Notification Access.
- Optional screen text inspection and text-target interaction after the user explicitly enables VIX Accessibility Service in Android settings.
- Read-only public HTTPS GET tool for text, JSON and XML responses. It blocks redirects, non-HTTPS URLs, nonstandard ports, private/local addresses and responses above 256 KB.
- Per-tool allow switches and per-action-category Allow / Ask / Block overrides.
- Launch Telegram, YouTube, Chrome, Spotify and WhatsApp (when installed).
- Open Android settings, Wi-Fi, Bluetooth and camera.
- Toggle flashlight (camera permission required), adjust media volume, read date/time and open a system timer.
- Layout respects system status/navigation bar insets to prevent the system bars covering the interface.

### Limitations
- Background wake listening is experimental, not a dedicated low-power keyword spotter. When it hears a supported safe local command, the service can execute it directly; app launches, timers, unsupported tasks and permission-dependent actions are handed to a notification that opens VIX when tapped. It repeatedly opens short on-device speech-recognition sessions, can use noticeable battery, and depends on Android 12+ on-device Russian recognition.
- Background wake listening remains separate from the in-app voice controls. It does not yet support hands-free multi-turn dialogue or interruption while its background TTS is speaking.
- Voice interruption uses Android's on-device recognizer while foreground TTS is active. Echo filtering is heuristic and behavior depends on the phone's audio routing, microphone, and recognition service; it still needs real-device validation.
- The lightweight Android Russian recognizer depends on the device speech service and its installed Russian offline language pack. The larger Parakeet and Nemotron models are downloaded separately. Optional cloud STT sends each completed utterance to the configured OpenAI-compatible endpoint only when explicitly enabled.
- Spoken responses depend on an installed local Russian TTS voice. If absent or disabled, text responses still work. Sound cues are generated locally and can be disabled independently.
- «Включи музыку» opens an installed music app; playback itself depends on that app.
- Recorded scenarios execute sequentially through registered local commands. Actions inside third-party apps still require a configured model provider and, where needed, the VIX Accessibility Service. The offline planner only handles known local commands and simple workspace operations.
- Termux 0.109 or newer must be installed, the `com.termux.permission.RUN_COMMAND` permission must be granted to VIX, and `allow-external-apps=true` must be enabled in Termux. These are explicit security gates.
- Termux commands run in the Termux app context. Commands may affect the user Termux files and environment, so VIX requests approval each time. See [Termux setup](docs/TERMUX_SETUP.md) before enabling it.
- The model planner uses a strict JSON tool-plan schema. Natural-language reply text streams into the UI for OpenAI-compatible providers; Gemini currently uses a non-streaming request. Only registered tools are exposed to model plans; unsupported actions are rejected.
- Sensitive actions require an approval dialog. The user can cancel a running task between tool steps; an active network request or Termux command may still finish before cancellation takes effect.
- Screen access and notification reading are opt-in Android special accesses. VIX cannot silently grant them, and Android may restrict or revoke them.
- Android permissions and OS restrictions remain in force.

### Build
Open in Android Studio and run the `app` configuration. Gradle 8.13, Android Gradle Plugin 8.7.3, Kotlin 2.0.21.


## Third-party acknowledgements

The frosted-glass backdrop uses [Cloudy](https://github.com/skydoves/Cloudy) by Skydoves (Apache-2.0). The bundled dark tech wallpaper is from [D3Ext/aesthetic-wallpapers](https://github.com/D3Ext/aesthetic-wallpapers) (MIT). Full notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).


VIX Assistant adapts selected Android interaction and UX concepts from [JARVIS for Android](https://github.com/AnaaySampat/jarvis) by AnaaySampat and contributors. The upstream project is distributed under the MIT License. The applicable notice is preserved in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). VIX's Kotlin/Jetpack Compose implementation remains a native adaptation; upstream Tauri, Rust and Web UI modules are not copied wholesale.


## VIX Dynamic Island

VIX can show a compact animated status capsule above other apps while a voice interaction is active. The capsule reports listening, thinking, speaking, or working states, can expand to show the current activity, and opens VIX when tapped. It is aligned to the display cutout when Android exposes cutout bounds.

To configure it, open **Настройки → Островок**. There you can enable or disable the overlay, calibrate its vertical position and run a preview. If Android has not granted **Display over other apps**, use the permission button on that settings page. The overlay stays hidden while VIX is in the foreground and during idle background wake-word standby; it appears for an active interaction when VIX is minimized.


### Voice quiet mode

Say **«Стоп»**, **«Цыц»**, **«Замолчи»**, **«Хватит»**, **«Тише»**, **«Отключись»**, or **«Прекрати слушать»** during an active voice session to stop the current response and enter quiet mode. VIX then ignores ordinary speech and waits for **VIX** or the configured wake phrase when background wake is enabled. Tapping the microphone or starting a typed request manually exits quiet mode.

VIX/Vex/Викс/Векс remain valid wake aliases even when a custom wake phrase is configured. A single keyword-spotting model can recognize only its trained keyword; when a custom phrase is configured, the background listener uses speech recognition so both the custom phrase and VIX aliases can be recognized.


### Tasks

Tasks are stored locally and persist across app restarts. VIX receives the current pending and completed task list in its model context, and direct voice commands can add, list, complete or delete tasks. On returning to the app, VIX speaks a reminder about unfinished tasks at most once every eight hours. This reminder currently runs on app resume; it is not an alarm that speaks while the app is closed.


## Dialog and Agent modes

The voice home screen has a persistent **Диалог / Агент** mode selector. Dialog mode keeps the everyday conversational workflow. Agent mode routes requests through the model planner even when a local shortcut could handle them, so complex work can be planned as steps, use the authorized workspace and tools, and be checked through the existing execution verification/retry policy. Agent mode does not bypass Android permissions, workspace selection, tool enablement or action approvals.

Voice-originated requests are identified separately from typed requests. The model is instructed to answer in concise, natural spoken language without Markdown, tables or long written lists, and to give brief progress updates during longer agent tasks.

The home-screen mode selector follows the segmented-control pattern from [ComposeCraft Jetpack Compose UI Kit](https://github.com/whoharsh0/jetpack-compose-ui-kit), adapted to VIX's dark blue glass styling and animated selection feedback.
