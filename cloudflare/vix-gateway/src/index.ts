export interface Env {
  ACCOUNT_ID: string;
  CF_AI_GATEWAY_TOKEN: string;
  VIX_CLIENT_TOKEN: string;
}

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });

function safeEqual(a: string, b: string): boolean {
  const encoder = new TextEncoder();
  const aa = encoder.encode(a);
  const bb = encoder.encode(b);
  if (aa.length !== bb.length) return false;
  let diff = 0;
  for (let i = 0; i < aa.length; i++) diff |= aa[i] ^ bb[i];
  return diff === 0;
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: {
        "access-control-allow-origin": "*",
        "access-control-allow-methods": "POST, GET, OPTIONS",
        "access-control-allow-headers": "authorization, content-type",
        "access-control-max-age": "86400",
      }});
    }
    if (url.pathname === "/health" && request.method === "GET") {
      return json({ ok: true, service: "vix-gateway", provider: "cloudflare-ai-gateway/openrouter" });
    }
    if (url.pathname !== "/v1/chat/completions" || request.method !== "POST") {
      return json({ error: { message: "Not found" } }, 404);
    }
    if (!env.ACCOUNT_ID || !env.CF_AI_GATEWAY_TOKEN || !env.VIX_CLIENT_TOKEN) {
      return json({ error: { message: "Gateway is not configured" } }, 503);
    }
    const auth = request.headers.get("authorization") ?? "";
    const supplied = auth.startsWith("Bearer ") ? auth.slice(7) : "";
    if (!safeEqual(supplied, env.VIX_CLIENT_TOKEN)) {
      return json({ error: { message: "Unauthorized" } }, 401);
    }

    const length = Number(request.headers.get("content-length") ?? "0");
    if (length > 256_000) return json({ error: { message: "Request too large" } }, 413);

    let body: Record<string, unknown>;
    try {
      body = await request.json() as Record<string, unknown>;
    } catch {
      return json({ error: { message: "Invalid JSON body" } }, 400);
    }
    if (typeof body.model !== "string" || !Array.isArray(body.messages) || body.messages.length === 0) {
      return json({ error: { message: "Expected model and non-empty messages" } }, 400);
    }
    if (body.messages.length > 80) return json({ error: { message: "Too many messages" } }, 400);

    const upstream = `https://gateway.ai.cloudflare.com/v1/${env.ACCOUNT_ID}/default/openrouter/v1/chat/completions`;
    const headers = new Headers({
      "content-type": "application/json",
      "cf-aig-authorization": `Bearer ${env.CF_AI_GATEWAY_TOKEN}`,
    });
    const accept = request.headers.get("accept");
    if (accept) headers.set("accept", accept);

    try {
      const response = await fetch(upstream, {
        method: "POST",
        headers,
        body: JSON.stringify(body),
      });
      const responseHeaders = new Headers({
        "content-type": response.headers.get("content-type") ?? "application/json",
        "cache-control": "no-store",
        "access-control-allow-origin": "*",
      });
      const requestId = response.headers.get("cf-ray");
      if (requestId) responseHeaders.set("x-vix-upstream-id", requestId);
      return new Response(response.body, { status: response.status, headers: responseHeaders });
    } catch {
      return json({ error: { message: "Unable to reach Cloudflare AI Gateway" } }, 502);
    }
  },
};
