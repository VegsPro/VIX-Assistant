# VIX Assistant roadmap

## Phase 1 - Foundation
- [x] Create native Android project
- [x] Establish the visual shell
- [ ] Add Gradle wrapper and CI build verification
- [ ] Add automated tests

## Phase 2 - AI engine
- [ ] Provider interface and secure settings
- [ ] OpenRouter and OpenAI-compatible provider
- [ ] Ollama endpoint support
- [ ] Streaming responses, cancellation and timeout handling

## Phase 3 - Voice
- [ ] Speech-to-text
- [ ] Text-to-speech
- [ ] Push-to-talk interaction
- [ ] Optional wake-word research within Android background limits

## Phase 4 - Assistant capabilities
- [ ] Conversation memory with user controls
- [ ] Task planner and tool registry
- [ ] Android intents and app launching
- [ ] File access through Android Storage Access Framework
- [ ] Optional Accessibility integration with explicit user consent

## Engineering rules
- Never embed API keys in source code.
- Ask before destructive or externally visible actions.
- Show tool progress and errors to the user.
- Treat model output and external content as untrusted input.
- Keep provider, voice and Android-control layers independently testable.
