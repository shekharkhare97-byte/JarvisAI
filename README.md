# J.A.R.V.I.S AI (Android)

Android assistant project. CI runs unit tests and assembles both Debug and
Release variants. The downloadable CI artifact is a **Debug APK**, signed with
the standard Android debug key for development/testing only. It is not a
production release and should not be distributed as a final public APK.

A production APK requires a user-controlled release keystore and signing
credentials configured as protected repository secrets. Never commit a
keystore or passwords. The current workflow deliberately does not invent or
create a permanent release identity.

The CI validation checks package id, minimum SDK, APK alignment, APK signature
verification, and records a SHA-256 checksum. Passing CI verifies compilation
and packaging; it does not prove runtime behavior on a physical phone, Play
Protect acceptance, microphone/wake-word accuracy, or third-party API access.

See `tts-server/README.md` for the optional Gemini speech service and its
deployment requirements.
