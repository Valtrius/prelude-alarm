#!/usr/bin/env bash
# Checks that an alarm rings after a restart of the phone, without the app being opened.
# Restarts the running emulator, moves its clock and erases the debug app's data on it.
# Pick the emulator with ANDROID_SERIAL when several devices are connected.
set -euo pipefail

cd "$(dirname "$0")/.."

APP=com.preludealarm.android.debug
APK=app/build/outputs/apk/debug/app-debug.apk

ADB=${ADB:-adb}
if ! command -v "$ADB" >/dev/null; then
  SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${LOCALAPPDATA:-$HOME/AppData/Local}/Android/Sdk}}
  ADB="$SDK/platform-tools/adb"
fi

shell() { MSYS_NO_PATHCONV=1 "$ADB" shell "$@" </dev/null | tr -d '\r'; }

await() {
  local what=$1 deadline=$((SECONDS + 120))
  shift
  until "$@" 2>/dev/null; do
    if [ "$SECONDS" -ge "$deadline" ]; then
      echo "Waited in vain for $what" >&2
      shell dumpsys alarm | grep -A4 "$APP" >&2 || true
      shell logcat -d -t 300 >&2 || true
      exit 1
    fi
    sleep 1
  done
  echo "Got $what"
}

boot_id() { shell cat /proc/sys/kernel/random/boot_id; }
restarted() {
  local id
  id=$(boot_id) && [ -n "$id" ] && [ "$id" != "$first_boot" ] && [ "$(shell getprop sys.boot_completed)" = 1 ]
}
# Read whole, since grep -q would break the pipe.
registered() { [ "$(shell dumpsys alarm | grep -c "origWhen ${alarm_time}000 .*$APP")" -gt 0 ]; }
rings() { [ "$(shell dumpsys activity services "$APP/com.preludealarm.android.ringing.RingingService" | grep -c "isForeground=true")" -gt 0 ]; }

if [ "$(shell getprop ro.boot.qemu)" != 1 ]; then
  echo "Not an emulator" >&2
  exit 1
fi

automatic_time=$(shell settings get global auto_time)
restore() {
  shell pm clear "$APP" >/dev/null || true
  shell cmd alarm set-time "$(date +%s)000" >/dev/null || true
  shell settings put global auto_time "$automatic_time" || true
}

"$ADB" install -r "$APK" </dev/null
trap restore EXIT
shell pm clear "$APP" >/dev/null
shell settings put global auto_time 0

# Far enough not to come during the restart.
now=$(shell date +%s)
alarm_time=$(((now / 60 + 30) * 60))
read -r hour minute <<<"$(shell date -d "@$alarm_time" "'+%H %M'")"
shell am start -W -n "$APP/com.preludealarm.android.ui.ClockRequestActivity" -a android.intent.action.SET_ALARM \
  --ei android.intent.extra.alarm.HOUR "$((10#$hour))" --ei android.intent.extra.alarm.MINUTES "$((10#$minute))" \
  --ez android.intent.extra.alarm.SKIP_UI true >/dev/null
await "the alarm" registered

first_boot=$(boot_id)
# Not adb reboot, which cuts the power: the system would forget that the app was ever opened.
shell svc power reboot || true
await "the restart" restarted
await "the alarm again" registered

shell cmd alarm set-time "$((alarm_time - 5))000" >/dev/null
await "the ringing" rings
