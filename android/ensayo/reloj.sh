#!/usr/bin/env bash
# Which clock sources a plain emulator offers, read only. No app, no account.
set -uo pipefail
echo "== FACT shell $(adb shell id -u) su $(adb shell su 0 id -u) kernel $(adb shell uname -r)"
adb shell cmd connectivity airplane-mode enable
offsets() { adb shell su 0 cat /proc/timer_list | tr -d '\r' | grep -A1 -E '\.get_time:' | grep -vE '^--' | sed 's/^/== FACT timer /'; }
adb shell su 0 head -8 /proc/timer_list | tr -d '\r' | sed 's/^/== FACT head /'
offsets
for i in 1 2 3; do
  adb shell dumpsys alarm | tr -d '\r' | grep -m1 'nowRTC=' | sed -E 's/=[0-9]{4}-[^ ]+ [^ ]+/=.../; s/^/== FACT alarm /'
  sleep 1
done
adb shell input keyevent KEYCODE_SLEEP; adb shell dumpsys battery unplug
adb shell cmd deviceidle force-idle deep; sleep 20
offsets | sed 's/FACT/FACT idle/'
adb shell cmd deviceidle unforce; adb shell dumpsys battery reset; adb shell input keyevent KEYCODE_WAKEUP; sleep 3
offsets | sed 's/FACT/FACT after/'
for f in "" "-v usec" "-v nsec"; do
  echo "== FACT format [$f]"; adb shell logcat -b events -v threadtime -v epoch $f -d -s device_idle:I | tr -d '\r' | tail -3 | sed 's/^/== FACT row /'
done
echo "== FACT end"
