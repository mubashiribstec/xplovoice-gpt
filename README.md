# XploVoice

XploVoice is a personal Android voice assistant. It listens only after the user taps the microphone, asks for confirmation before actions, and stores its local records on the device.

## Current scope

- Voice command recognition uses Android `SpeechRecognizer`.
- Command understanding uses either the Vercel AI Gateway or Google Gemini. Add at least one key under **Settings → API Keys**.
- Calls to contacts require Contacts access, show the resolved number for confirmation, and require Android's call permission before placing the call.
- Calls and reminders can be scheduled. If Android cannot place a scheduled call automatically, XploVoice keeps it visible in **Schedule** and offers an **Open dialer** action.
- Themes follow the system by default, with Light and Dark options.
- Call records and learned data are stored locally in Room.

### Cellular AI call limit

XploVoice can manage a cellular call when it is selected as the default phone app, but Android reserves cellular call audio capture for system components. A sideloaded app cannot stream both sides of a carrier call to Deepgram or inject the agent's speech back into that call. XploVoice therefore does not start a call agent or upload call audio. The in-call screen explains this limit and keeps ordinary call controls available.

### Not available yet

The accessibility service exposes screen-reading and interaction helpers, but the command-to-screen automation loop is not implemented. Video posting and email reading commands report that they are unavailable instead of claiming success. Search currently opens Google results in the browser; it does not yet summarize live results in XploVoice.

## Setup

1. Open the project in Android Studio and sync Gradle.
2. Install the app on an Android 8.0+ device.
3. Grant microphone access when you first use voice commands. Contact and call permissions are requested only when needed.
4. Add a Vercel AI Gateway key, a Gemini key, or both in Settings. Keys are stored with Android encrypted preferences and are never written to request logs.
5. Optional Android permissions and special access can be reviewed from **Settings → Privacy & access**.

No API keys belong in source control. The app has no server, account system, analytics, or advertising.

## Build versions

| Component | Version |
| --- | ---: |
| Android Gradle Plugin | 8.13.2 |
| Kotlin | 2.4.21 |
| KSP | 2.3.15 |
| Compile / target SDK | 36 / 36 |
| Minimum SDK | 26 |
| AndroidX Core | 1.19.1 |
| AppCompat | 1.8.0 |
| Material Components | 1.13.0 |
| Activity / Fragment | 1.13.0 / 1.9.0 |
| Lifecycle | 2.11.1 |
| Navigation | 2.10.1 |
| Hilt | 2.58 |
| Room | 2.8.5 |
| OkHttp | 5.5.0 |
| Retrofit | 3.0.0 |
| Gson | 2.13.2 |
| Coroutines | 1.10.2 |
| Android Security Crypto | 1.1.0 |

Dependency versions are pinned in `gradle/libs.versions.toml`.

