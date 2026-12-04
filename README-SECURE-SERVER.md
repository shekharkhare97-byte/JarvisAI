# JARVIS Secure AI Gateway

The Cloudflare Worker keeps the Gemini API key on the server. The Android app sends requests to `POST /api/generate` with a bearer app token. Never place the Gemini API key in the Android app or GitHub.

## Existing Worker

The configured production Worker is named `jarvis-ai`:

`https://jarvis-ai.shekharkhare97.workers.dev`

Use the base URL only in the Android app. Do not append `/health` or `/api/generate` to the saved URL.

## Required Cloudflare production secrets

In Cloudflare Dashboard → Workers & Pages → jarvis-ai → Settings → Variables and Secrets, configure these as **Secrets** in the **Production** environment:

- `GEMINI_API_KEY` — Google AI Studio Gemini API key.
- `JARVIS_APP_TOKEN` — a long random app-to-Worker token. It must exactly match the token saved in the Android app. Never share it in chat or commit it to GitHub.

Optional text variable:

- `GEMINI_MODEL` — defaults to `gemini-2.5-flash`.

## Routes

- `GET /` — dashboard.
- `GET /health` — reports whether both secrets are configured; it does not verify the token saved on a particular phone.
- `POST /api/generate` — authenticated Gemini generateContent proxy.

## Android setup

1. Open JARVIS AI.
2. Enter `https://jarvis-ai.shekharkhare97.workers.dev` as the Worker URL.
3. Enter the exact value configured as the Cloudflare `JARVIS_APP_TOKEN` secret.
4. Tap **Secure Server सेटिंग सेव्ह करा**.
5. Tap **CHECK SERVER CONNECTION**. Both Gemini key and App token should show OK.
6. Enable JARVIS Accessibility in Android Settings for phone automation. Ordinary AI questions also currently use the accessibility service instance, so keep it enabled while using the app.
7. Grant microphone permission before using voice input.

The app saves the URL and token locally, so they should not need to be entered every time. Clearing app data or reinstalling the app may remove them.

## Security and limitations

A shared bearer token embedded in a client app can be extracted by a determined attacker. This is a basic private-use integration, not strong public-app authentication. Add per-device enrollment, short-lived credentials, and rate limiting before public distribution. Do not let AI responses approve payments, bypass the lock screen, or perform other sensitive actions without explicit device-owner confirmation.

Phone automation depends on Android Accessibility support and each app's UI. It cannot guarantee that every app, button, screen, or third-party workflow is automatable.
