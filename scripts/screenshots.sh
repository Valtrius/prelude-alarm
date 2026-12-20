#!/usr/bin/env bash
# Refreshes the README screenshots in docs/screenshots from a running emulator or device.
# Pick the device with ANDROID_SERIAL when several are connected.
# The debug app's data on that device is erased: the screenshots use demo alarms.
set -euo pipefail

cd "$(dirname "$0")/.."

APP=com.preludealarm.android.debug
RUNNER=$APP.test/androidx.test.runner.AndroidJUnitRunner
TEST=com.preludealarm.android.ReadmeScreenshots
OUT=docs/screenshots

ADB=${ADB:-adb}
if ! command -v "$ADB" >/dev/null; then
  SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${LOCALAPPDATA:-$HOME/AppData/Local}/Android/Sdk}}
  ADB="$SDK/platform-tools/adb"
fi
if [ -z "${JAVA_HOME:-}" ] && [ -d "/c/Program Files/Android/Android Studio/jbr" ]; then
  export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
fi

shell() { MSYS_NO_PATHCONV=1 "$ADB" shell "$@" | tr -d '\r'; }
setting() { shell settings get "$1" "$2"; }
restore_setting() {
  if [ -z "$3" ] || [ "$3" = "null" ]; then shell settings delete "$1" "$2" >/dev/null; else shell settings put "$1" "$2" "$3"; fi
}

if [ -z "${ANDROID_SERIAL:-}" ]; then
  devices=$("$ADB" devices | tr -d '\r' | awk 'NR > 1 && $2 == "device" { print $1 }')
  if [ "$(printf '%s\n' "$devices" | grep -c .)" -ne 1 ]; then
    echo "Set ANDROID_SERIAL to one of the connected devices:" >&2
    printf '%s\n' "$devices" >&2
    exit 1
  fi
  export ANDROID_SERIAL=$devices
fi

./gradlew --quiet installDebug installDebugAndroidTest

night=$(shell cmd uimode night | sed 's/.*: //')
time_format=$(setting system time_12_24)
immersive_tip=$(setting secure immersive_mode_confirmations)
animations=$(setting global window_animation_scale)/$(setting global transition_animation_scale)/$(setting global animator_duration_scale)
app_locales=$(shell cmd locale get-app-locales "$APP" | sed -n 's/.*\[\(.*\)\].*/\1/p')

restore() {
  set +e
  IFS=/ read -r window transition animator <<<"$animations"
  restore_setting global window_animation_scale "$window"
  restore_setting global transition_animation_scale "$transition"
  restore_setting global animator_duration_scale "$animator"
  restore_setting system time_12_24 "$time_format"
  restore_setting secure immersive_mode_confirmations "$immersive_tip"
  shell cmd uimode night "$night" >/dev/null
  shell "cmd locale set-app-locales $APP --locales '$app_locales'" >/dev/null
  shell pm clear "$APP" >/dev/null
}
trap restore EXIT

shell input keyevent KEYCODE_WAKEUP
shell wm dismiss-keyguard
shell settings put global window_animation_scale 0
shell settings put global transition_animation_scale 0
shell settings put global animator_duration_scale 0
shell settings put system time_12_24 12
# The screenshots hide the system bars: skip the tip Android shows the first time.
shell settings put secure immersive_mode_confirmations confirmed

mkdir -p "$OUT"
log=$(mktemp)
for theme in light dark; do
  # Each run starts from empty data, with what the setup card asks for already granted.
  shell pm clear "$APP" >/dev/null
  shell pm grant "$APP" android.permission.POST_NOTIFICATIONS
  shell appops set "$APP" USE_FULL_SCREEN_INTENT allow || true
  shell dumpsys deviceidle whitelist +"$APP" >/dev/null
  shell cmd locale set-app-locales "$APP" --locales en-US
  shell cmd uimode night "$([ "$theme" = dark ] && echo yes || echo no)" >/dev/null

  # The test reports each screen it shows as a status line, then waits for the file signaling the capture.
  MSYS_NO_PATHCONV=1 "$ADB" shell am instrument -w -r -e class "$TEST" "$RUNNER" | tee "$log" | while IFS= read -r line; do
    case ${line%$'\r'} in
      "INSTRUMENTATION_STATUS: screenshot="*)
        name=${line#*=}
        name=${name%$'\r'}
        "$ADB" exec-out screencap -p >"$OUT/$name-$theme.png" </dev/null
        shell run-as "$APP" touch files/screenshot-taken </dev/null
        echo "$OUT/$name-$theme.png"
        ;;
    esac
  done
  if ! grep -q "OK (" "$log"; then
    cat "$log" >&2
    exit 1
  fi
done
rm "$log"
