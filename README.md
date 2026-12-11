# XploVoice

XploVoice is a personal Android voice assistant. The home screen and launcher use the XploVoice logo supplied by the owner. Voice actions are shown for confirmation before they run, and personal memories stay in the on-device database.

## What works

- Android `SpeechRecognizer` handles tap-to-speak commands.
- Optional “Xplo” wake-word listening uses Android's on-device recognizer on supported Android 12+ devices. It is opt-in, runs with a visible microphone notification, and can be stopped from that notification.
- A small set of common actions works without an AI key: open common apps or websites, search Google, call a named contact or number after confirmation, set a relative reminder, save a memory, and teach an exact phrase correction.
- Other command understanding uses Vercel AI Gateway first and Google Gemini as a fallback. Add one or both keys in **Settings → API Keys**.
- Calls and reminders are confirmed before scheduling or dialing. XploVoice asks for phone permission before queuing an automatic call. If exact-alarm access is off, Android may deliver the scheduled action late and the app tells you.
- Memory and correction entries can be added and deleted under **Learn**. Memory facts remain local. Exact phrase corrections are applied on-device; the corrected command is then sent to whichever AI provider you configured for understanding.
- The activity log and call history are stored locally in Room.
- Light, Dark, and System themes are available.
- Settings shows permission status and provides controls for notifications, exact alarms, battery optimization, and the default phone app.
- API keys are encrypted with Android encrypted preferences.

## Limits

- Search opens Google results in the browser; it does not read or summarize the results inside XploVoice.
- XploVoice can open Gmail, Facebook, and other apps, but it cannot read email contents or post videos inside them. The previous accessibility helper had no command loop, so that service and its permission prompt were removed.
- Live Deepgram voice chat is an on-screen conversation. It does not join cellular calls. Android does not expose carrier-call audio to ordinary sideloaded apps, so cellular calls stay normal calls; the call UI explains this limit.
- AI-backed command understanding needs an internet connection and a Vercel or Gemini key. Deepgram chat needs a separate Deepgram key.
- Calls by contact name need Contacts access. Direct dialing and automatic scheduled calls need Phone permission. Android still asks the owner to approve sensitive permissions and special access in system settings.

## Install and setup

1. Install the APK on Android 8.0+ (minimum API 26).
2. Grant microphone access when using voice commands. Contacts, Phone, and notification access are requested only when a feature needs them.
3. For local shortcuts, try “open WhatsApp”, “search Google for xplosole.com”, “call Ali”, or “remind me to stretch in 10 minutes”. Google search needs internet access.
4. Add a Vercel AI Gateway or Gemini key for other phone commands. Add a Deepgram key for live voice chat.
5. Enable **Xplo** wake word in Settings if your device supports Android's on-device recognizer.

Keys are not stored in source control or printed in request logs. The app has no backend, account system, ads, or analytics.

## Build and test

- Android Gradle Plugin: 9.5.3
- Gradle: 9.9.4
- Kotlin: 2.5.0
- KSP: 2.3.15
- Compile SDK: Android 17 preview API 37.2
- Target SDK: Android 16 API 36
- Minimum SDK: Android 8.0 API 26
- AndroidX Core: 1.18.0
- AppCompat: 1.8.0
- Material Components: 1.13.0
- Activity / Fragment: 1.13.0 / 1.9.1
- Lifecycle: 2.11.1
- Navigation: 2.10.1
- Hilt: 2.61
- Room: 2.8.5
- OkHttp: 5.5.0
- Retrofit: 3.0.0
- Gson: 2.15.0
- Coroutines: 1.11.0
- Android Security Crypto: 1.1.0

Dependency versions are pinned in `gradle/libs.versions.toml`. The Android build workflow runs unit tests, builds the debug APK, and exercises the home, Learn, Settings, and memory-navigation screens on an Android 12 emulator.

