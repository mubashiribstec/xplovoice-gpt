#!/usr/bin/env bash
set -euo pipefail

apk_path="app/build/outputs/apk/debug/app-debug.apk"
package_name="com.xplovoice.app"

adb install -r "$apk_path"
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

dump_ui() {
  adb shell uiautomator dump --compressed /sdcard/xplovoice-window.xml >/dev/null
  adb exec-out cat /sdcard/xplovoice-window.xml | tr -d '\r'
}

assert_visible() {
  local label="$1"
  if ! dump_ui | grep -Fq "$label"; then
    echo "Expected UI text was not visible: $label"
    adb logcat -d -s AndroidRuntime:E ActivityTaskManager:E || true
    exit 1
  fi
}

tap_label() {
  local label="$1"
  local bounds
  bounds="$(dump_ui | python3 -c 'import re,sys,xml.etree.ElementTree as ET
label=sys.argv[1]
root=ET.fromstring(sys.stdin.read())
for node in root.iter():
    if node.attrib.get("text") == label or node.attrib.get("content-desc") == label:
        bounds=node.attrib.get("bounds", "")
        match=re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
        if match:
            x1,y1,x2,y2=map(int, match.groups())
            print((x1+x2)//2, (y1+y2)//2)
            raise SystemExit(0)
raise SystemExit(1)' "$label")" || {
    echo "Could not find a tappable control labelled: $label"
    exit 1
  }
  adb shell input tap ${bounds% *} ${bounds#* }
  sleep 2
}

assert_visible "YOUR PHONE, IN YOUR VOICE"
tap_label "Learn"
assert_visible "Memory"
assert_visible "Corrections"
assert_visible "No memories yet."
tap_label "Corrections"
assert_visible "No corrections yet."
tap_label "Home"
tap_label "Settings"
assert_visible "API Keys"
assert_visible "Remove all saved keys"
tap_label "View all memories"
assert_visible "No memories yet."

echo "Android 12 smoke passed: launch, home, Learn tabs, Settings, and memory navigation."

