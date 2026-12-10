import express from "express";
import { GoogleGenAI } from "@google/genai";

const app = express();
app.use(express.json({ limit: "32kb" }));

const apiKey = process.env.GEMINI_API_KEY;
if (!apiKey) throw new Error("Set GEMINI_API_KEY in the server environment.");
const ttsAi = new GoogleGenAI({ apiKey, apiVersion: "v1beta" });
const ttsCache = new Map();
const requestTimes = new Map();

function pcm16ToWav(pcm, sampleRate = 24000, channels = 1) {
  const header = Buffer.alloc(44);
  const byteRate = sampleRate * channels * 2;
  header.write("RIFF", 0); header.writeUInt32LE(36 + pcm.length, 4);
  header.write("WAVE", 8); header.write("fmt ", 12); header.writeUInt32LE(16, 16);
  header.writeUInt16LE(1, 20); header.writeUInt16LE(channels, 22);
  header.writeUInt32LE(sampleRate, 24); header.writeUInt32LE(byteRate, 28);
  header.writeUInt16LE(channels * 2, 32); header.writeUInt16LE(16, 34);
  header.write("data", 36); header.writeUInt32LE(pcm.length, 40);
  return Buffer.concat([header, pcm]);
}

function rateLimit(req, res, next) {
  const now = Date.now(), key = req.ip || "unknown";
  const recent = (requestTimes.get(key) || []).filter((t) => now - t < 60000);
  if (recent.length >= 30) return res.status(429).json({ error: "Rate limit reached" });
  recent.push(now); requestTimes.set(key, recent); next();
}

app.post("/api/tts", rateLimit, async (req, res) => {
  try {
    const { text, voice = "Leda", lang = "mr-IN" } = req.body || {};
    if (typeof text !== "string" || !text.trim()) return res.status(400).json({ error: "Text required" });
    if (voice !== "Leda") return res.status(400).json({ error: "Unsupported voice" });
    if (!["mr-IN", "hi-IN", "en-IN"].includes(lang)) return res.status(400).json({ error: "Unsupported language" });
    const cleanText = text.trim().slice(0, 600);
    const key = voice + ":" + lang + ":" + cleanText;
    if (ttsCache.has(key)) return res.json({ mimeType: "audio/wav", audioBase64: ttsCache.get(key) });

    const style = lang === "mr-IN"
      ? "A beautifully natural, sweet and soothing Maharashtrian woman speaking one-to-one in the familiar, caring way of a wise, kind person from the listener's own home. It should feel like a real relaxed conversation, never like an AI reading a script. Use a gentle smile in the voice, warm feminine resonance, soft but clear articulation, naturally varied intonation and connected conversational phrasing. Keep a comfortable medium pace: calm, never sluggish; use only brief, meaningful pauses and do not stretch syllables. Speak everyday Marathi in Devanagari with an authentic Maharashtra accent and familiar, respectful warmth. Let questions, reassurance and greetings each sound emotionally appropriate rather than using one repeated tune. Avoid robotic rhythm, flat pitch, excessive sweetness, whispering, theatrical acting, announcer delivery, singing or exaggerated breathiness."
      : lang === "hi-IN"
        ? "A naturally sweet, warm Indian woman speaking in everyday Hindi to someone she cares about, like a wise and affectionate family member chatting comfortably at home. Gentle smiling tone, soft clear feminine resonance, smooth connected phrasing, subtle pitch movement, relaxed unhurried rhythm and natural pauses. Sound sincere and soothing, never like a narrator, announcement, cartoon, singer or robot."
        : "A naturally sweet, warm Indian woman speaking in everyday Indian English to someone she cares about, like a wise and affectionate family member chatting comfortably at home. Gentle smiling tone, soft clear feminine resonance, smooth connected phrasing, subtle pitch movement, relaxed unhurried rhythm and natural pauses. Sound sincere and soothing, never like a narrator, announcement, cartoon, singer or robot.";
    let audioBase64;
    let quotaExceeded = false;
    for (const model of ["gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts"]) {
      try {
        const response = await ttsAi.models.generateContent({
          model,
          contents: [{ role: "user", parts: [{ text: cleanText, speechMetadata: { style } }] }],
          config: {
            responseModalities: ["AUDIO"],
            speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: voice } } }
          }
        });
        const part = response.candidates?.[0]?.content?.parts?.find((p) => p.inlineData?.data);
        if (part?.inlineData?.data) {
          const bytes = Buffer.from(part.inlineData.data, "base64");
          const mime = part.inlineData.mimeType || "audio/wav";
          audioBase64 = /audio\/(l16|pcm)/i.test(mime) ? pcm16ToWav(bytes).toString("base64") : bytes.toString("base64");
          break;
        }
      } catch (error) {
        const message = String(error?.message || error);
        if (/RESOURCE_EXHAUSTED|quota|429/i.test(message)) quotaExceeded = true;
        console.error("Gemini TTS model failed:", message);
      }
    }
    if (!audioBase64) {
      if (quotaExceeded) return res.status(429).json({ error: "Gemini free-tier TTS quota exhausted. Android fallback voice should be used." });
      return res.status(502).json({ error: "Gemini TTS audio generation failed. Android fallback voice should be used." });
    }
    if (ttsCache.size >= 60) ttsCache.delete(ttsCache.keys().next().value);
    ttsCache.set(key, audioBase64);
    return res.json({ mimeType: "audio/wav", audioBase64 });
  } catch (error) {
    console.error("TTS error:", error?.message || error);
    return res.status(500).json({ error: "TTS error" });
  }
});

app.get("/health", (_req, res) => res.json({ ok: true, service: "jarvis-gemini-tts" }));
const port = Number(process.env.PORT || 8787);
app.listen(port, "0.0.0.0", () => console.log("JARVIS Gemini TTS listening on " + port));
