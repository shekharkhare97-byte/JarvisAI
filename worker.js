export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const cors = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
      "Cache-Control": "no-store"
    };
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    const json = (data, status = 200) => new Response(JSON.stringify(data), {
      status, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
    });

    if (url.pathname === "/" && request.method === "GET") {
      return new Response(DASHBOARD, { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" } });
    }
    if (url.pathname === "/health" && request.method === "GET") {
      return json({
        service: "JARVIS Secure AI Gateway",
        status: "online",
        apiKeyConfigured: Boolean(env.GEMINI_API_KEY),
        appTokenConfigured: Boolean(env.JARVIS_APP_TOKEN),
        model: env.GEMINI_MODEL || "gemini-2.5-flash"
      });
    }
    if (url.pathname !== "/api/generate" || request.method !== "POST") {
      return json({ error: "Not found" }, 404);
    }
    if (!env.GEMINI_API_KEY || !env.JARVIS_APP_TOKEN) {
      return json({ error: "Server setup incomplete. Add GEMINI_API_KEY and JARVIS_APP_TOKEN secrets." }, 503);
    }
    const auth = request.headers.get("Authorization") || "";
    if (auth !== `Bearer ${env.JARVIS_APP_TOKEN}`) {
      return json({ error: "Unauthorized" }, 401);
    }

    let body;
    try { body = await request.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
    if (!body || !Array.isArray(body.contents)) return json({ error: "Expected Gemini contents array" }, 400);
    const payload = JSON.stringify(body);
    if (payload.length > 24000) return json({ error: "Request too large" }, 413);

    const model = env.GEMINI_MODEL || "gemini-2.5-flash";
    const upstream = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
        body: payload
      }
    );
    const result = await upstream.text();
    return new Response(result, {
      status: upstream.status,
      headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
    });
  }
};

const DASHBOARD = `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>J.A.R.V.I.S Control Center</title>
<style>
:root{color-scheme:dark;--bg:#050b16;--panel:#0b1728;--line:#123d59;--cyan:#22d3ee;--green:#4ade80;--muted:#9bb3c9}
*{box-sizing:border-box}body{margin:0;background:radial-gradient(ellipse at 50% -10%,#103b56 0,transparent 45%),var(--bg);color:#eef8ff;font:15px system-ui,Arial}
main{max-width:1050px;margin:auto;padding:28px 18px 50px}.top{display:flex;justify-content:space-between;align-items:center;gap:16px;flex-wrap:wrap}
h1{margin:0;color:var(--cyan);letter-spacing:.14em;font-size:clamp(27px,5vw,42px);text-shadow:0 0 20px #0891b2}
.sub{color:var(--muted);margin-top:6px}.pill{border:1px solid #176047;color:var(--green);padding:9px 14px;border-radius:99px;background:#08251d}
.hero{margin:24px 0;padding:24px;border:1px solid var(--line);border-radius:22px;background:linear-gradient(120deg,#0a2033,#071321);display:flex;justify-content:space-between;align-items:center;gap:20px}
.mic{width:90px;height:90px;border:2px solid var(--cyan);border-radius:50%;display:grid;place-items:center;font-size:40px;color:var(--cyan);box-shadow:0 0 28px #0891b255}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:14px}.card{background:linear-gradient(145deg,#0c1b2e,#081321);border:1px solid var(--line);border-radius:18px;padding:19px;min-height:130px}
.label{color:var(--muted);font-size:12px;letter-spacing:.12em}.value{font-size:20px;font-weight:700;margin:12px 0 5px}.ok{color:var(--green)}.pending{color:#fbbf24}
.log{margin-top:16px;background:#081321;border:1px solid var(--line);border-radius:18px;padding:20px}.row{display:flex;justify-content:space-between;gap:12px;padding:9px 0;border-bottom:1px solid #12283b}.row:last-child{border:0}
footer{color:#7791a9;font-size:12px;margin-top:18px}
</style></head><body><main>
<div class="top"><div><h1>J.A.R.V.I.S</h1><div class="sub">Personal AI • Secure Control Center</div></div><div class="pill" id="status">● Checking server…</div></div>
<section class="hero"><div><div class="label">VOICE ASSISTANT</div><h2>नमस्कार! मी तयार आहे.</h2><div class="sub">मराठी • हिंदी • English</div></div><div class="mic">🎙</div></section>
<section class="grid">
<div class="card"><div class="label">AI CONNECTION</div><div class="value" id="ai">Checking…</div><div class="sub" id="model">Gemini model</div></div>
<div class="card"><div class="label">API KEY SECURITY</div><div class="value ok">● Server-side secret</div><div class="sub">Key is never shown on this dashboard</div></div>
<div class="card"><div class="label">APP AUTHENTICATION</div><div class="value" id="auth">Checking…</div><div class="sub">App requests require authorization</div></div>
<div class="card"><div class="label">PHONE AUTOMATION</div><div class="value">Android Accessibility</div><div class="sub">Camera, apps and device actions depend on phone permissions</div></div>
</section>
<section class="log"><div class="label">SYSTEM ACTIVITY</div><div class="row"><span>Gateway status</span><strong id="gateway">Waiting</strong></div><div class="row"><span>API secret</span><strong id="secret">Waiting</strong></div><div class="row"><span>Last health check</span><strong id="checked">—</strong></div></section>
<footer>JARVIS dashboard preview • Never enter or display your API key on this page.</footer>
</main><script>
(async()=>{try{const r=await fetch('/health',{cache:'no-store'});const d=await r.json();document.getElementById('status').textContent=d.status==='online'?'● SERVER ONLINE':'● SERVER ISSUE';document.getElementById('ai').textContent=d.apiKeyConfigured?'Gemini configured':'Setup required';document.getElementById('ai').className='value '+(d.apiKeyConfigured?'ok':'pending');document.getElementById('model').textContent='Model: '+d.model;document.getElementById('auth').textContent=d.appTokenConfigured?'Protected':'Setup required';document.getElementById('auth').className='value '+(d.appTokenConfigured?'ok':'pending');document.getElementById('gateway').textContent=d.status;document.getElementById('secret').textContent=d.apiKeyConfigured?'Configured • hidden':'Not configured';document.getElementById('checked').textContent=new Date().toLocaleString()}catch(e){document.getElementById('status').textContent='● NOT CONNECTED';document.getElementById('ai').textContent='Server unreachable'}})();
</script></body></html>`;
