const ALLOWED_MODELS = new Set(["gemini-3.8-flash", "gemini-3.5-flash-lite"]);
const MAX_BODY_BYTES = 4 * 1024 * 1024;
const MAX_OUTPUT_TOKENS = 1024;

function json(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "access-control-allow-origin": "*",
      "access-control-allow-methods": "POST, GET, OPTIONS",
      "access-control-allow-headers": "content-type, x-jarvis-api-key",
      ...extraHeaders,
    },
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, {
      status: 204,
      headers: {
        "access-control-allow-origin": "*",
        "access-control-allow-methods": "POST, GET, OPTIONS",
        "access-control-allow-headers": "content-type",
        "access-control-max-age": "86400",
      },
    });
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "jarvis-ai-proxy", keyStoredServerSide: Boolean(env.GEMINI_API_KEY) });
    }
    if (request.method !== "POST" || url.pathname !== "/api/chat") {
      return json({ error: "Not found" }, 404);
    }
    const clientApiKey = request.headers.get("x-jarvis-api-key") || "";
    if (clientApiKey.length > 512) return json({ error: "Invalid API key header" }, 400);
    const apiKey = clientApiKey || env.GEMINI_API_KEY;
    if (!apiKey) return json({ error: "AI service is not configured" }, 503);

    const model = url.searchParams.get("model") || "gemini-3.8-flash";
    if (!ALLOWED_MODELS.has(model)) return json({ error: "Model not allowed" }, 400);

    const ip = request.headers.get("cf-connecting-ip") || "unknown";
    // Cloudflare's edge rate-limit binding is the primary per-IP guard.
    if (env.CHAT_LIMITER) {
      const decision = await env.CHAT_LIMITER.limit({ key: ip });
      if (!decision.success) return json({ error: "Too many requests; try again shortly" }, 429);
    }

    const declaredLength = Number(request.headers.get("content-length") || 0);
    if (declaredLength > MAX_BODY_BYTES) return json({ error: "Request is too large" }, 413);

    let payload;
    try {
      const raw = await request.text();
      if (new TextEncoder().encode(raw).byteLength > MAX_BODY_BYTES) {
        return json({ error: "Request is too large" }, 413);
      }
      payload = JSON.parse(raw);
    } catch {
      return json({ error: "Invalid JSON request" }, 400);
    }

    if (!payload || typeof payload !== "object" ||
        !Array.isArray(payload.contents) || payload.contents.length < 1 ||
        payload.contents.length > 12) {
      return json({ error: "Invalid chat contents" }, 400);
    }
    const generation = payload.generationConfig || {};
    const requestedTokens = Number(generation.maxOutputTokens || 512);
    if (!Number.isFinite(requestedTokens) || requestedTokens < 1 || requestedTokens > MAX_OUTPUT_TOKENS) {
      return json({ error: "Output token limit exceeded" }, 400);
    }
    payload.generationConfig = { ...generation, maxOutputTokens: Math.min(requestedTokens, 512) };

    try {
      const upstream = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`,
        {
          method: "POST",
          headers: {
            "content-type": "application/json",
            "x-goog-api-key": apiKey,
          },
          body: JSON.stringify(payload),
          signal: AbortSignal.timeout(30000),
        },
      );
      const body = await upstream.text();
      return new Response(body, {
        status: upstream.status,
        headers: {
          "content-type": upstream.headers.get("content-type") || "application/json",
          "cache-control": "no-store",
          "access-control-allow-origin": "*",
        },
      });
    } catch (error) {
      console.error("Gemini proxy request failed:", error?.message || "unknown error");
      return json({ error: "AI server did not respond; please try again" }, 502);
    }
  },
};
