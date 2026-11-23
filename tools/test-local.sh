#!/bin/bash
set -euo pipefail
project="$(cd "$(dirname "$0")/.." && pwd)"
adb="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
serial="${1:-emulator-5560}"
variant="${2:-release}"
[[ "$variant" == release || "$variant" == debug ]] || { echo 'Build type must be release or debug' >&2; exit 1; }
[[ "$serial" =~ ^emulator-[0-9]+$ ]] || { echo 'Emulator only' >&2; exit 1; }
test "$("$adb" -s "$serial" shell getprop ro.kernel.qemu | tr -d '\r')" = 1
android_user="$("$adb" -s "$serial" shell am get-current-user | tr -d '\r')"
"$adb" -s "$serial" shell settings --user "$android_user" put system time_12_24 24
"$adb" -s "$serial" install --user "$android_user" --no-incremental -r "$project/widget/build/outputs/apk/$variant/widget-$variant.apk"
"$adb" -s "$serial" install --user "$android_user" --no-incremental -r "$project/widget/build/outputs/apk/androidTest/$variant/widget-$variant-androidTest.apk"
output="$("$adb" -s "$serial" shell am instrument --user "$android_user" -w me.elizarov.weather.test/me.elizarov.weather.WidgetSmoke)"
printf '%s\n' "$output"
printf '%s' "$output" | grep -q 'PASS: RemoteViews'
