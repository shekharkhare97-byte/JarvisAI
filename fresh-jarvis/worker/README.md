# JARVIS secure AI backend

1. Install Wrangler and authenticate with Cloudflare.
2. From this directory, create the secret: `npx wrangler secret put GEMINI_API_KEY`.
3. Deploy: `npx wrangler deploy`.
4. Copy the deployed Worker HTTPS root URL. The current Worker accepts POST requests at its root URL.
5. In the JARVIS app, enter the HTTPS Worker URL.

The Gemini API key belongs only in the Worker secret. Never place it in Android source code or the APK.
