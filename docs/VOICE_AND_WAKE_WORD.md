# VIX Voice Interaction and Wake Word

## Product naming

- Product and application name: **VIX Assistant**.
- Spoken wake word / assistant address: **«Векс»**.
- The wake-word recognizer must accept natural variants such as «Векс», «Привет, Векс», «Эй, Векс» and «Векс, ...».
- Do not require the user to say the exact phrase «Привет, VIX».

## Expected interaction

VIX must distinguish between an address-only utterance and a request that already contains an instruction:

| User says | Expected behavior |
| --- | --- |
| «Векс» | Wake and begin listening for the request. |
| «Привет, Векс» | Wake, greet briefly, and listen. |
| «Векс, включи музыку» | Wake and execute the music request without asking the user to repeat it. |
| «Эй, Векс, открой Telegram» | Open Telegram if the required capability and permission are available. |
| «Векс, какая погода?» | Process the question and answer. |
| «Векс, поставь таймер на 10 минут» | Start the timer through an available, permission-compliant tool. |

Punctuation, pauses, and minor speech-recognition variations must not make the assistant miss an otherwise clear address.

## Conversation behavior

1. If the utterance contains only the wake word or greeting, acknowledge it and listen for the next utterance.
2. If the utterance contains both the wake word and a request, preserve the request and send it directly to the task planner. Never discard it and ask the user to repeat it.
3. After waking, keep the conversation session active for a configurable period. During that session, the user should be able to speak naturally without repeating «Векс» before every sentence.
4. Support interruption / barge-in: when VIX is speaking, the user can start speaking and VIX should stop or pause TTS and process the new input.
5. Provide clear listening, thinking, speaking, success, and error states. Do not claim a device action succeeded until its tool confirms success.
6. Make wake-word sensitivity, follow-up listening timeout, voice activation, and hands-free mode configurable.

## Recognition architecture

Use a dedicated wake-word / keyword-spotting layer for «Векс», separate from full speech-to-text. After detection, capture the complete utterance and pass it to speech recognition and the assistant pipeline. This avoids relying on a continuously running general-purpose speech recognizer as the only wake-word mechanism.

The implementation should:
- Support Russian recognition first, while keeping the design extensible to other languages.
- Handle «Векс» at the beginning of a command and common greeting / attention prefixes.
- Avoid triggering on every unrelated occurrence of similar-sounding words. Use configurable sensitivity and a short confirmation / visual feedback path where appropriate.
- Prefer on-device wake-word detection where feasible, with an explicit explanation of battery and compatibility trade-offs.
- Keep microphone processing local for wake-word detection when the selected engine supports it. Do not send ambient audio to a cloud model just to detect the wake word.
- Allow the user to disable hands-free listening and use push-to-talk instead.

## Current prototype (0.4.0)

The app includes an optional, user-started microphone foreground service. It repeatedly runs Android on-device Russian speech recognition and checks the recognized utterance for «Векс». When detected, it posts a notification containing the full utterance; tapping the notification opens VIX and passes that utterance to the local command handler. The user can stop the listener from the in-app control or the notification action.

This is an experimental compatibility bridge, not the final wake-word architecture. It is not a dedicated low-power keyword spotter, may consume noticeable battery, requires Android 12+ with an available on-device recognizer, and Android/OEM power policies may interrupt it. Background recognition currently requires tapping the notification before the command is processed. Continuous hands-free follow-up dialogue, barge-in, and true low-power keyword spotting remain future work.

## Android platform constraints

Hands-free listening must be implemented within Android's microphone, foreground-service, notification, permission, and background-start restrictions. Request microphone permission clearly and explain why it is needed. Do not attempt to bypass Android permission or background-execution restrictions. If uninterrupted background wake-word listening is unavailable in a particular device or OS state, show the limitation and provide a supported fallback such as a foreground notification, push-to-talk, or supported assistant integration.

## Acceptance criteria

- «Векс» wakes the assistant.
- «Привет, Векс» wakes the assistant.
- «Векс, включи музыку» is handled as one utterance and the command is not lost.
- «Векс, открой Telegram» is handled as one utterance.
- Follow-up speech in an active session does not require the wake word each time.
- The user can interrupt spoken output.
- Wake-word and hands-free settings are user-configurable.
- Permission denial, microphone unavailability, false activation, and recognition failure are surfaced honestly and do not crash the app.
- Automated tests cover wake-word phrase normalization and extraction of the command following the wake word.
