# VIX Assistant roadmap

## Implemented foundation
- [x] Native Android project and dark blue Compose shell
- [x] System bar insets and scrollable main screen
- [x] Russian on-device speech recognition and local TTS
- [x] Experimental foreground wake listener with explicit opt-in and stop notification
- [x] Continuous in-app voice turn loop (the app listens again after its spoken response)
- [x] Local command parser and Android intents for supported apps and system screens
- [x] Rule-based offline task planner for supported local commands
- [x] Tool registry, task coordinator, progress events, bounded plans and retry-safe tool retries
- [x] Local conversation history and context retrieval
- [x] Model provider settings for OpenRouter, OpenAI, Grok, Ollama and Gemini
- [x] API credentials encrypted with Android Keystore
- [x] Model-backed JSON task planning with strict registered-tool allow-list
- [x] User-selectable Low / Balanced / High / Custom autonomy mode
- [x] Per-tool allow switches and per-category Allow / Ask / Block overrides
- [x] CI validation without producing APK artifacts during development
- [x] Unit tests for wake phrase parsing, offline planner routing, autonomy policy and agent execution

## Remaining before the first full release build
- [ ] Dedicated low-power wake-word detector for «Векс» (current background bridge uses repeated on-device speech-recognition sessions; this is experimental and may use significant battery)
- [ ] True barge-in while TTS is speaking
- [x] Streaming planner reply text to the UI for OpenAI-compatible providers (Gemini currently uses non-streaming generation)
- [ ] Streaming speech output / true barge-in while TTS is speaking
- [x] Cancellation of in-flight model HTTP requests
- [x] Configurable retries for idempotent tools (network timeouts are currently fixed)
- [x] Interactive approval UI for sensitive actions
- [x] Custom per-category autonomy rules and per-tool permission UI
- [x] Android Storage Access Framework workspace: list/read/write text files with explicit user-granted URI access
- [x] Notification history reader behind Android Notification Access consent
- [x] Screen text inspection and text-target click tool behind explicit Accessibility consent
- [x] Read-only public HTTPS GET tool with URL, port, redirect, response-size and private-network restrictions
- [x] Media play/pause/next/previous controls through active media sessions (requires Notification Access)
- [ ] Additional system settings and broader app-specific integrations
- [x] Termux RUN_COMMAND bridge with execution result callback and per-command approval (requires user-granted Termux permission and allow-external-apps setting)
- [ ] Stronger tool-level verification against actual Android state
- [x] Conversation memory clear control (search and selective deletion remain)
- [ ] UI/device testing across Android versions and OEM battery policies
- [ ] Full test pass, then one release APK build and artifact verification

## Engineering rules
- Never embed API keys in source code or plain logs.
- Use Android Keystore for stored provider credentials.
- Ask before destructive or externally visible actions.
- Show tool progress, failures and verification state.
- Treat model output and external content as untrusted input.
- Keep provider, voice, memory and Android-control layers independently testable.
