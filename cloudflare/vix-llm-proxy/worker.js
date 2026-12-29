/**
 * VIX Assistant OpenAI-compatible cloud model proxy.
 *
 * Required Worker secrets:
 *   VIX_PROXY_TOKEN       Token accepted from the Android app.
 *   UPSTREAM_API_KEY      Provider key stored only in Cloudflare.
 *
 * Worker variables:
 *   UPSTREAM_BASE_URL     e.g. https://openrouter.ai/api/v1
 *   UPSTREAM_MODEL        optional default model ID
 */
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }
    if (url.pathname === "/health" && request.method === "GET") {
      return Response.json({ ok: true, service: "vix-llm-proxy" }, { headers: corsHeaders() });
    }
    if (url.pathname !== "/v1/chat/completions" || request.method !== "POST") {
      return Response.json({ error: { message: "Not found" } }, { status: 404, headers: corsHeaders() });
    }
    const auth = request.headers.get("Authorization") || "";
    if (!env.VIX_PROXY_TOKEN || auth !== `Bearer ${env.VIX_PROXY_TOKEN}`) {
      return Response.json({ error: { message: "Unauthorized" } }, { status: 401, headers: corsHeaders() });
    }
    if (!env.UPSTREAM_API_KEY || !env.UPSTREAM_BASE_URL) {
      return Response.json({ error: { message: "Proxy upstream is not configured" } }, { status: 503, headers: corsHeaders() });
    }
    let body;
    try {
      body = await request.json();
    } catch {
      return Response.json({ error: { message: "Invalid JSON" } }, { status: 400, headers: corsHeaders() });
    }
    if (env.UPSTREAM_MODEL) body.model = env.UPSTREAM_MODEL;
    const upstreamUrl = env.UPSTREAM_BASE_URL.replace(/\/$/, "") + "/chat/completions";
    const upstream = await fetch(upstreamUrl, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": `Bearer ${env.UPSTREAM_API_KEY}`,
        "Accept": body.stream ? "text/event-stream" : "application/json"
      },
      body: JSON.stringify(body)
    });
    const headers = new Headers(upstream.headers);
    for (const [key, value] of Object.entries(corsHeaders())) headers.set(key, value);
    headers.delete("content-length");
    return new Response(upstream.body, { status: upstream.status, headers });
  }
};

function corsHeaders() {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
    "Cache-Control": "no-store"
  };
}
