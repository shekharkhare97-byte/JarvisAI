export default {
  async fetch(request, env) {
    const cors = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type",
      "Content-Type": "application/json; charset=utf-8"
    };
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (request.method !== "POST") return Response.json({ error: "POST required" }, { status: 405, headers: cors });
    if (!env.GEMINI_API_KEY) return Response.json({ error: "AI backend key is not configured" }, { status: 503, headers: cors });
    try {
      const body = await request.json();
      const message = String(body.message || "").trim();
      if (!message || message.length > 8000) return Response.json({ error: "Message is empty or too long" }, { status: 400, headers: cors });
      const system = "You are JARVIS, a helpful mobile assistant. Reply naturally and concisely in the user's language. For Marathi, use Devanagari script. Never claim a phone action was completed unless the Android app confirms it. Do not request passwords, OTPs, or payment credentials.";
      const upstream = await fetch("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + encodeURIComponent(env.GEMINI_API_KEY), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: system }] },
          contents: [{ role: "user", parts: [{ text: message }] }],
          generationConfig: { temperature: 0.7, maxOutputTokens: 700 }
        })
      });
      const data = await upstream.json();
      if (!upstream.ok) return Response.json({ error: data.error?.message || "Gemini request failed" }, { status: 502, headers: cors });
      const reply = data.candidates?.[0]?.content?.parts?.map(p => p.text || "").join("").trim();
      if (!reply) return Response.json({ error: "AI returned an empty response" }, { status: 502, headers: cors });
      return Response.json({ reply }, { headers: cors });
    } catch (error) {
      return Response.json({ error: "Request failed: " + String(error.message || error) }, { status: 500, headers: cors });
    }
  }
};
