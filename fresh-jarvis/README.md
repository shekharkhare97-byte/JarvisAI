# Fresh JARVIS Android app

This is a new native Kotlin + Jetpack Compose project in an isolated directory and branch.

## Current scaffold
- Sky-blue circular JARVIS dashboard
- Marathi speech recognition through Android's installed speech recognizer
- Marathi text-to-speech (device voice availability varies)
- Secure backend chat client; API key stays server-side
- Android AccessibilityService starter for explicit, user-requested screen actions

## Build
Requires JDK 17 and Gradle 8.10:
`gradle :app:assembleDebug`

GitHub Actions workflow builds a debug APK on pushes to `fresh-jarvis/**`.

## Important
The chat backend must be deployed and its HTTPS URL entered in the app. Add the Gemini key as a Cloudflare Worker secret named `GEMINI_API_KEY`. The app currently does not implement autonomous phone control, wake-word listening, camera analysis, notification reading, SMS or WhatsApp sending. Those require additional permission-gated modules and on-device tests. Accessibility is off until the user explicitly enables it in Android Settings.
