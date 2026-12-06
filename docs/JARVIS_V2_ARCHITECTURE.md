# JARVIS V2: memory, real-time work and safe self-improvement

## User-visible contract
- Understand natural Marathi, romanized Marathi, Hindi, English and mixed-language requests.
- Route every utterance through one intent planner; do not rely on fixed keyword gates.
- Record task start, completion/failure and timestamps locally. A task is not marked complete until the Android action is verified.
- Answer "what did I do yesterday?" from the local activity ledger, using the device's local time zone.
- Keep user-approved durable facts separate from transient task history.
- Offer a list of supported settings/features when asked what can be changed.
- Changes to supported preferences are proposals; apply only after the user explicitly approves the exact change.
- Never allow model output to execute arbitrary code, rewrite APK files, or silently grant Android permissions.

## Lock-screen and background operation
- Use Android foreground-service and microphone permissions only after the user enables the feature.
- A lock screen does not grant unrestricted operation. Android/OEM restrictions, microphone foreground-service rules, keyguard security and protected app screens still apply.
- Queue tasks that cannot safely complete while locked and ask the user to unlock/confirm when needed.
- Never claim an action succeeded without an OS/app result confirming it.

## Security
- Block payment, UPI, banking transfers, PIN and OTP handling in both planner and executor.
- Calls, messages, installs/uninstalls and setting changes require a clear confirmation before execution.
- Never store passwords, PINs, OTPs or payment credentials in memory.
- Provide a user-controlled way to clear activity history and approved facts.

## Components added
- `AssistantMemoryStore`: on-device SQLite task ledger, yesterday query, task search, approved facts and clear-memory operation.
- `AssistantChangeManager`: allowlisted preference proposals and explicit approve/reject.
- These components are foundations; they must be wired into the voice/action lifecycle before the app can honestly claim end-to-end memory or self-improvement.
