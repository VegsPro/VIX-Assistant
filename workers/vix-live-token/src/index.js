export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }
    if (url.pathname !== "/token" || request.method !== "POST") {
      return json({ error: "Not found" }, 404);
    }
    if (!env.OPENAI_API_KEY || !env.VIX_REALTIME_GATE_TOKEN) {
      return json({ error: "Worker secrets are not configured" }, 503);
    }
    const supplied = (request.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
    if (!constantTimeEqual(supplied, env.VIX_REALTIME_GATE_TOKEN)) {
      return json({ error: "Unauthorized" }, 401);
    }
    let body = {};
    try { body = await request.json(); } catch (_) {}
    const requestedModel = typeof body.model === "string" ? body.model : "gpt-realtime-2.1";
    const allowedModels = new Set(["gpt-realtime-2.1"]);
    const model = allowedModels.has(requestedModel) ? requestedModel : "gpt-realtime-2.1";

    try {
      const upstream = await fetch("https://api.openai.com/v1/realtime/client_secrets", {
        method: "POST",
        headers: {
          "Authorization": "Bearer " + env.OPENAI_API_KEY,
          "Content-Type": "application/json",
          "Cache-Control": "no-store"
        },
        body: JSON.stringify({
          expires_after: { anchor: "created_at", seconds: 120 },
          session: {
            type: "realtime",
            model,
            audio: { output: { voice: "marin" } }
          }
        })
      });
      const responseBody = await upstream.text();
      return new Response(responseBody, {
        status: upstream.status,
        headers: {
          ...corsHeaders(),
          "Content-Type": "application/json",
          "Cache-Control": "no-store"
        }
      });
    } catch (error) {
      return json({ error: "Could not create Realtime client secret" }, 502);
    }
  }
};

function constantTimeEqual(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function corsHeaders() {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
    "Cache-Control": "no-store"
  };
}

function json(value, status = 200) {
  return new Response(JSON.stringify(value), {
    status,
    headers: { ...corsHeaders(), "Content-Type": "application/json", "Cache-Control": "no-store" }
  });
}
