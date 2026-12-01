# JARVIS Secure AI Gateway

This Worker keeps the Gemini API key on the server. The Android app should call `POST /api/generate` with the Gemini request JSON and an Authorization bearer token; it must never contain the Gemini API key.

## Required Cloudflare Worker secrets

Set these in **Cloudflare Dashboard → Workers & Pages → jarvis-secure-ai → Settings → Variables and Secrets**:

- `GEMINI_API_KEY` — the Gemini key from Google AI Studio (Secret).
- `JARVIS_APP_TOKEN` — a long random app-to-gateway token (Secret). Generate a unique value; do not reuse your Gemini key.

Optional plain-text variable:
- `GEMINI_MODEL` — defaults to `gemini-2.5-flash`.

## Routes

- `GET /` — status dashboard (does not reveal secrets).
- `GET /health` — non-secret health status.
- `POST /api/generate` — authenticated Gemini generateContent proxy.

## Deploy

Create a Worker named `jarvis-secure-ai`, paste `worker.js`, add the two secrets, and deploy. Do not commit secrets to GitHub.

## Important security note

A static bearer token embedded in an APK can be extracted by a determined attacker. It is a first migration step, not strong per-user authentication. Before wide/public distribution, add per-device enrollment with short-lived signed tokens and rate limiting. Keep payment approval and Android device authentication local to the phone; never let an AI response authorize a payment or bypass the lock screen.
