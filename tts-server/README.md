# JARVIS Gemini Natural Voice backend

Node.js 20+ HTTPS service. It keeps `GEMINI_API_KEY` on the server and exposes
`POST /api/tts` for the Android app.

## Deploy
1. Deploy this folder as a Node.js web service on a host that supplies HTTPS.
2. Add the environment secret `GEMINI_API_KEY` in that host's dashboard. Never
   commit it or place it in the APK.
3. Set the start command to `npm start`.
4. Check `https://YOUR-HOST/health` returns an `ok: true` response.
5. In JARVIS Settings → Gemini Natural Voice, save
   `https://YOUR-HOST/api/tts` and choose Kore or Zephyr.

The service tries `gemini-3.8-flash-tts`, then
`gemini-3.8-flash-lite-tts`. Google controls model availability, quotas and
any charges; do not assume unlimited free generation. This service has a
small in-memory cache and basic per-IP rate limit, not full production abuse
protection.

Android sends `{text, lang, voice}` and receives
`{mimeType: "audio/wav", audioBase64}`. If cloud TTS is not configured or
fails, the app falls back to the installed Android TTS voice. Locked-screen
notification and incoming-call announcements remain on local TTS so urgent
announcements are not delayed by network latency.
