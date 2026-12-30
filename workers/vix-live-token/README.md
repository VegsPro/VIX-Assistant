# VIX Live token Worker

This Cloudflare Worker keeps the permanent OpenAI API key off the Android device and issues short-lived Realtime client secrets.

## Deploy

1. Create a Cloudflare Worker from \`workers/vix-live-token/src/index.js\`.
2. Add Worker secrets:
   - \`OPENAI_API_KEY\`: your permanent OpenAI API key with Realtime API access.
   - \`VIX_REALTIME_GATE_TOKEN\`: a long random token used as the app-to-Worker shared access key.
3. Deploy the Worker.
4. In VIX Assistant > Settings > Assistant > Voice > VIX Live, enter:
   - Worker URL ending in \`/token\`
   - the same \`VIX_REALTIME_GATE_TOKEN\` value.
5. Save and start a Live session.

Never put the permanent OpenAI API key in the APK or in the app's Worker access-token field.

The Worker currently allows only \`gpt-realtime-2.1\`, issues 120-second client secrets, disables caching, and requires a shared bearer token. Add Cloudflare rate limiting/WAF rules before exposing it publicly. The app establishes WebRTC directly with OpenAI after receiving the ephemeral secret.
