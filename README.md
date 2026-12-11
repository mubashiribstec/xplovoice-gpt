# XploVoice

XploVoice is a personal Android voice assistant. Commands are started by tapping the microphone; optional wake-word listening is available on supported Android 12+ devices and stays visible as a microphone foreground-service notification. The app asks for confirmation before actions and stores local records on the device.

## Current scope

- Voice command recognition uses Android `SpeechRecognizer`.
- Command understanding uses either the Vercel AI Gateway or Google Gemini. Add at least one key under **Settings → API Keys**.
- Calls to contacts require Contacts access, show the resolved number for confirmation, and require Android's call permission before placing the call.
- Calls and reminders can be scheduled. If Android cannot place a scheduled call automatically, XploVoice keeps it visible in **Schedule** and offers an **Open dialer** action.
- Themes follow the system by default, with Light and Dark options.
- Optional wake-word mode uses Android's on-device recognizer for “Xplo”; it runs only after the user enables it and can be stopped from its ongoing notification.
- Live voice chat uses Deepgram's Voice Agent WebSocket, streaming microphone audio directly to Deepgram and playing its replies on the phone. Deepgram's turn detection stops playback when you start speaking over it.
- Call records and learned data are stored locally in Room.

### Cellular AI call limit

XploVoice can manage a cellular call when it is selected as the default phone app, but Android reserves cellular call audio capture for system components. A sideloaded app cannot stream both sides of a carrier call to Deepgram or inject the agent's speech back into that call. XploVoice therefore does not start a call agent or upload call audio. The in-call screen explains this limit and keeps ordinary call controls available.

Deepgram live voice chat is a separate, on-screen conversation and does not join or control cellular calls.

### Not available yet

The accessibility service exposes screen-reading and interaction helpers, but the command-to-screen automation loop is not implemented. Video posting and email reading commands report that they are unavailable instead of claiming success. Search currently opens Google results in the browser; it does not yet summarize live results in XploVoice.

## Setup

1. Open the project in Android Studio and sync Gradle.
2. Install the app on an Android 8.0+ device.
3. Grant microphone access when you first use voice commands. Contact and call permissions are requested only when needed. On supported Android 12+ devices, Settings also offers an opt-in “Xplo” wake word using the on-device speech recognizer and a visible microphone notification.
4. Add a Vercel AI Gateway key, a Gemini key, or both in Settings for phone commands. Add a Deepgram API key for live voice chat. Keys are stored with Android encrypted preferences and are never written to request logs.
5. Optional Android permissions and special access can be reviewed from **Settings → Privacy & access**.

No API keys belong in source control. The app has no server, account system, analytics, or advertising.

## Build versions

| Component | Version |
| --- | ---: |
| Android Gradle Plugin | 9.4.1 |
| Gradle | 9.8.1 |
| Kotlin | 2.5.0 |
| Kotlin metadata JVM | 2.5.0 |
| KSP | 2.3.15 |
| Compile / target SDK | 37.2 / 36 |
| Minimum SDK | 26 |
| AndroidX Core | 1.18.0 |
| AppCompat | 1.8.0 |
| Material Components | 1.13.0 |
| Activity / Fragment | 1.13.0 / 1.9.1 |
| Lifecycle | 2.11.1 |
| Navigation | 2.10.1 |
| Hilt | 2.61 |
| Room | 2.8.5 |
| OkHttp | 5.5.0 |
| Retrofit | 3.0.0 |
| Gson | 2.13.2 |
| Coroutines | 1.10.2 |
| Android Security Crypto | 1.1.0 |

Dependency versions are pinned in `gradle/libs.versions.toml`.
