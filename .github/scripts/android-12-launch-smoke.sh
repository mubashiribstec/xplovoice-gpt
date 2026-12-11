#!/usr/bin/env bash
set -euo pipefail

apk_path="app/build/outputs/apk/debug/app-debug.apk"
package_name="com.xplovoice.app"

adb install "$apk_path"
adb logcat -c

if ! adb shell am start -W -n "$package_name/.ui.MainActivity"; then
  echo "Android could not start XploVoice. Recent runtime logs:"
  adb logcat -d -s AndroidRuntime:E ActivityTaskManager:E || true
  exit 1
fi

sleep 8
process_id="$(adb shell pidof "$package_name" | tr -d '\r\n ' || true)"
if [[ -z "$process_id" ]]; then
  echo "XploVoice closed after launch on Android 12. Recent runtime logs:"
  adb logcat -d -s AndroidRuntime:E ActivityTaskManager:E || true
  exit 1
fi

echo "XploVoice stayed open on Android 12 (process $process_id)."

