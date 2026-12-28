# VIX Assistant

VIX Assistant is an Android-first personal AI assistant project.

## Current foundation
- Native Android app using Kotlin and Jetpack Compose
- Dark navy / blue visual foundation
- Modular architecture planned for AI providers, voice, memory and Android tools
- No API keys are stored in the repository

## Build
Open the project in Android Studio (Hedgehog or newer) and run the `app` configuration.
The project uses Gradle 8.9, Android Gradle Plugin 8.7.3 and Kotlin 2.0.21.

## Planned modules
- `app`: Android UI and app lifecycle
- `core`: assistant orchestration, task planning and permissions
- `ai`: provider abstraction (OpenAI-compatible APIs, OpenRouter, Ollama)
- `voice`: speech recognition and text-to-speech
- `tools`: explicitly permissioned Android actions
- `memory`: local conversation and preference storage

## Safety and Android limitations
Actions that affect other apps or device settings will require the appropriate Android permission or user confirmation. Accessibility access, background microphone use and wake-word listening will be opt-in and documented. The assistant must not claim an action succeeded unless Android confirms it.

## Package
Initial application ID: `com.vegspro.vixassistant`.
