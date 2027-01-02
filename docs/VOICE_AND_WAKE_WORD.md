# VIX Voice Interaction and Wake Word

## Wake phrase

The assistant name is configurable. The default wake phrase is **VIX**. The parser accepts the configured name and common Russian recognition variants: «Викс», «Векс», «VIX», including prefixes such as «эй», «слушай» and «привет». The wake phrase must be at the beginning of the recognized utterance.

## Current background implementation

The optional `WakeWordService` is a microphone foreground service. It must be explicitly enabled by the user while VIX is open:

1. Grant microphone permission.
2. In voice settings, enable **«Разрешить фоновую работу»**.
3. Enable **«Пробуждать по имени»**.
4. Keep the persistent foreground-service notification visible.

When the app is opened again, VIX attempts to restore this service if both switches remain enabled and microphone permission is still granted. The service uses the selected local speech recognizer: Android's on-device Russian recognizer when selected and available, otherwise the configured local Soniqo speech model. Ambient wake audio is not sent to the configured cloud speech endpoint.

**Important:** this is not yet a dedicated low-power keyword spotter. It repeatedly runs general speech recognition and checks the final transcript for the assistant name. Accuracy, latency and battery use therefore depend on the selected recognizer, offline language pack, microphone route, background noise and device power management. It can miss «Викс» even while the service notification is present.

## What happens after detection

- An address-only phrase such as «Викс» is acknowledged with speech and the service opens a short follow-up listening window.
- Basic app launch/home commands and media transport commands can be handled directly by the background service.
- Other requests are handed to the normal VIX assistant pipeline through a notification. Android generally does not allow an ordinary app to launch its Activity freely from the background, so the user may need to tap that notification.
- The wake notification keeps its Activity PendingIntent while the service updates its listening-status text. Opening VIX acknowledges and clears the pending hand-off.

The current implementation does **not** yet provide a full hands-free AI conversation from every background state, a Siri-style floating overlay/orb, or interruption of background TTS by a new utterance.

## Media commands

The media tool supports play, pause, stop, next, previous and favorite. If the user asks VIX to open a particular app for music, the selected app is saved locally as the preferred music app. Later transport commands are routed to that app's active Android media session. VIX does not silently fall back to YouTube Music when a preferred app has no active media session.

Favorite uses Android's media-session heart rating action. It only works when the music app exposes that capability; otherwise VIX reports that the app does not support it. Starting playback or selecting a track may still require an initial interaction inside the music app.

## Weather responses

Weather requests must use the live weather tool, not model memory. After receiving weather data, VIX should give a short natural-language summary and practical advice, while keeping all reported facts accurate. It should not read raw weather fields aloud as a repetitive list.

## Android platform constraints

The microphone foreground service must be started while the app is visible and the required microphone permission is granted. Android 12+ restricts starting foreground services from the background; Android 14+ enforces the microphone foreground-service type and while-in-use permission checks. Android may also limit background execution through OEM battery management.

Swiping the app from Recents is not the same as force-stopping it, but OEM task managers may still terminate background work. After a user force-stop in Android settings, an ordinary app cannot restart itself until the user launches it again. VIX does not attempt to bypass these system restrictions.

Official Android documentation:
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://developer.android.com/develop/background-work/services/fgs/service-types

## Next step for Alice-like wake behavior

A dedicated on-device keyword spotter should replace continuous general speech recognition. The openWakeWord Android port is a candidate runtime:
- https://github.com/msnilsen/openwakeword-android

Its bundled models currently target English phrases (Hey Jarvis, Alexa, Hey Mycroft). A separate custom ONNX model trained for the Russian wake phrase «Викс» is required before this runtime can reliably detect VIX. Reusing an English model and simply renaming it would be misleading and would not make it recognize «Викс».


## Системный жест Android Assistant

VIX регистрируется через Android VoiceInteractionService. Чтобы свайп вызывал VIX:

1. В настройках Android открой **Приложения → Приложения по умолчанию → Цифровой помощник**.
2. Выбери **VIX Assistant** как приложение цифрового помощника. В VIX это же действие доступно в **Настройки → Ассистент → Голос → Назначить VIX системным ассистентом**.
3. Включи жестовую навигацию, если она выключена.
4. На стандартной Android-навигации ассистент вызывается свайпом внутрь от нижнего левого или правого угла. Свайп вверх от центра нижнего края обычно выполняет действие «Домой», а не запускает ассистента.
5. Разреши VIX доступ к микрофону. При системном вызове VoiceInteractionSession запускает foreground microphone service, который использует существующий распознаватель VIX и передаёт распознанную фразу в обработчик команд.

### Infinix / XOS

На Infinix названия пунктов могут различаться между версиями XOS. В приложении **Настройки** используй поиск по словам **«Цифровой помощник»**, **«Приложения по умолчанию»** или **«Assistant»**. Для жестовой навигации обычно: **Система → Системная навигация → Жесты**. Затем выбери VIX в качестве цифрового помощника Android.

Если нижний свайп по центру просто возвращает на главный экран, попробуй свайп от нижнего угла внутрь: центр и углы обрабатываются Android по-разному.
