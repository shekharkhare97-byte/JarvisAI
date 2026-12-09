# JARVIS Gemini Natural Voice backend

Node.js 20+ HTTPS service. It keeps `GEMINI_API_KEY` on the server and exposes
`POST /api/tts` for the Android app.

## Deploy
1. Deploy this folder as a Node.js web service on a host that supplies HTTPS.
2. Add the environment secret `GEMINI_API_KEY` in that host's dashboard. Never
   commit it or place it in the APK.
3. Set the start command to `npm start`.
4. Check `https://YOUR-HOST/health` returns an `ok: true` response.
5. The Android app uses its built-in HTTPS endpoint by default. No URL, token,
   or voice-name entry is required for normal use. Advanced endpoint settings
   are optional; the backend accepts the voice name `Leda` only.

The service tries `gemini-3.8-flash-tts`, then
`gemini-3.8-flash-lite-tts`. Google controls model availability, quotas and
any charges; do not assume unlimited free generation. This service has a
small in-memory cache and basic per-IP rate limit, not full production abuse
protection.

Android sends `{text, lang, voice}` and receives
`{mimeType: "audio/wav", audioBase64}`. If cloud TTS is not configured or
fails, the dashboard falls back to the installed Android TTS voice. The
installed voice and language-pack availability vary by device. Locked-screen
notification and incoming-call announcements currently use the cloud voice
path; verify their fallback behavior on the target phone before relying on
spoken alerts.
