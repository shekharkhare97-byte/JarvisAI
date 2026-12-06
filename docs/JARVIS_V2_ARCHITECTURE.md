# JARVIS V2 — target architecture

This branch is the clean V2 track. The existing app is preserved on
`maya-style-rebuild`; this branch separates the assistant brain from the
Android UI and device executor so changes can be tested as one integrated
release instead of many tiny builds.

## Product target
- Natural, interruptible Marathi/Hindi/English conversation; understand
  romanized Marathi and mixed-language requests.
- One intent planner for every utterance (not fixed keyword matching).
- Android action executor for app launch, contacts/calls, messaging,
  accessibility UI actions, camera, notifications, alarms/timers, and
  permitted device settings.
- Persistent conversation and user-approved memories.
- Responsive Maya-inspired UI and natural installed TTS voices.
- Optional speaker verification is a separate on-device feature; speech
  recognition alone is not speaker identity.
- Foreground microphone operation must be visible and user-controlled.

## Safety and platform boundaries
- No autonomous payments, UPI, banking, PIN/OTP, or financial approvals.
- Calls/messages/install/uninstall/download/settings changes use explicit
  confirmation where appropriate.
- Android may require user action for app installation, restricted settings,
  permissions, and some background operations. Accessibility cannot bypass
  secure screens or OS protections.
- TV/audio detection must be opt-in and must not be represented as proof of
  who is speaking or whether the user is watching TV.

## V2 foundation in this commit
- `AssistantCommand`: typed action contract and defensive JSON parser.
- `AssistantPlanner`: multilingual, intent-first model contract.
- `AssistantPolicy`: central safety and confirmation rules.

Next integration stages: connect the planner to voice input; route all speech
through it; implement permission-aware Android executors; then integrate
conversation memory, TTS, UI, and device health monitors. A successful CI
build is not proof of real-device behavior; each action needs device testing.
