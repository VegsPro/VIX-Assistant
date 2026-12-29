# VIX cloud model proxy

This Worker receives OpenAI-compatible chat-completion requests from VIX, authenticates the app with a private proxy token, and forwards requests to the configured cloud model provider. The provider API key stays in Cloudflare, not in the Android app.

## Deploy

1. Create a Cloudflare Worker and paste `worker.js` (or deploy this folder with Wrangler).
2. Add these Worker secrets:
   - `VIX_PROXY_TOKEN`: a long random token used only by VIX.
   - `UPSTREAM_API_KEY`: your OpenRouter/OpenAI-compatible provider key.
3. Add this Worker variable:
   - `UPSTREAM_BASE_URL`: for OpenRouter use `https://openrouter.ai/api/v1`.
4. Optional variable:
   - `UPSTREAM_MODEL`: set a fixed model ID on the server. If omitted, VIX's selected model ID is forwarded.
5. Deploy and check `https://YOUR-WORKER.workers.dev/health`.

## VIX settings

Choose **Облачный сервер / свой API** and enter:
- Model ID: your provider's model ID (unless `UPSTREAM_MODEL` is set).
- API URL: `https://YOUR-WORKER.workers.dev/v1`.
- API key: the `VIX_PROXY_TOKEN` value, not the upstream provider key.

VIX streams responses using the OpenAI-compatible `/chat/completions` endpoint. The Worker forwards the stream without caching it.

## Security notes

- Keep both secrets in Cloudflare Worker secrets. Never commit them to this repository.
- Use HTTPS only.
- Restrict Worker access further if you publish the endpoint widely (rate limits, account-level auth, or IP controls).
- The Worker is a proxy, not a model host. Provider usage and billing still apply.
