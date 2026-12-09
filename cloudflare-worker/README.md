# JARVIS Gemini chat proxy (Cloudflare Worker)

This Worker keeps `GEMINI_API_KEY` on Cloudflare and exposes
`POST /api/chat?model=gemini-3.8-flash`. The Android app sends the normal
Gemini `generateContent` JSON body to this endpoint. Images and Google Search
grounding options in the request body are passed through.

## Deploy to the existing Worker

The Worker name is `jarvis-ai`, matching
`https://jarvis-ai.shekharkhare97.workers.dev`.

There is also a manual GitHub Actions deployment workflow. Add these two
repository Actions secrets under **Settings → Secrets and variables → Actions**:
`CLOUDFLARE_API_TOKEN` (scoped to deploy Workers) and
`CLOUDFLARE_ACCOUNT_ID`. Do not paste either value into chat or source files.
Then open **Actions → Deploy JARVIS Cloudflare Worker → Run workflow**.
The existing `GEMINI_API_KEY` must remain configured as a Cloudflare Worker
secret; the GitHub workflow does not read or replace it.

For command-line deployment instead:

1. Install Node.js 20+ and Wrangler, then open this directory:
   `cd cloudflare-worker`
2. Confirm rate-limit namespace `2026120909` is unused in your Cloudflare account. If it is already used, change `namespace_id` in `wrangler.toml` to another unique positive integer. Use Wrangler 4.36.0 or later.\n3. Store the Google key as a Cloudflare secret (never in Git or the APK):
   `npx wrangler secret put GEMINI_API_KEY`
   If the secret already exists on this Worker, keep it; do not print or paste
   its value into source control.
4. Deploy:
   `npx wrangler deploy`
5. Verify:
   `https://jarvis-ai.shekharkhare97.workers.dev/health`
   It should return `ok: true` and `keyStoredServerSide: true`.
6. Test a real chat from the Android app. The health endpoint only checks
   configuration, not Google quota, model availability, or billing.

## Security and cost controls

- No Gemini API key or static app token is embedded in the APK.
- The Worker accepts only the two model IDs used by the app, limits requests
  to 12 per IP per minute through Cloudflare's edge rate-limit binding, limits
  request bodies to 4 MiB, limits conversation turns to 12, and caps output
  at 512 tokens.
- A public mobile endpoint cannot prove that a caller is the genuine APK.
  Rate limiting reduces casual abuse but is not user authentication or a
  guarantee against distributed abuse. Monitor Cloudflare and Google usage,
  and add stronger device attestation / account quotas before broad public
  distribution.
- Gemini availability, Search grounding eligibility, quotas and charges are
  controlled by Google. "Free" or unlimited use is not guaranteed.
- Keep the Cloudflare secret private. Never put it in app resources, build
  config, GitHub source, screenshots, or chat.

The Android app uses the Worker URL directly over HTTPS. It no longer sends
`x-goog-api-key` to Google and no longer requires a locally saved Gemini key.
