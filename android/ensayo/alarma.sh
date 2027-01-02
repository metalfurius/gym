#!/usr/bin/env bash
# The delivered release APK, its own long or short alarm, no network, no account.
set -euo pipefail
rig="$PWD/android/ensayo"; repo="$PWD/entrega"; work="$RUNNER_TEMP/alarma"; mkdir -p "$work"; chmod 700 "$work"
serial=emulator-5554; export ANDROID_SERIAL=$serial; pkg=es.codeoverdose.gym
export GYM_LOCAL_DOZE_ALARM=disposable-api36-demo-only GCLOUD_PROJECT=demo-gym-sync
export FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8189 # names the gate asks for; nothing listens there
sdk="$ANDROID_HOME/build-tools/35.0.0"
# No network before the app exists on this phone, and a firewall behind it.
adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; adb shell svc data disable
for t in iptables ip6tables; do adb shell su 0 $t -I OUTPUT ! -o lo -j REJECT; done
sleep 4; adb shell dumpsys connectivity | grep -q 'Active default network: none'
adb install "$SIGNED_APK" >/dev/null; adb install "$TEST_APK" >/dev/null
adb shell pm grant $pkg android.permission.POST_NOTIFICATIONS
installed=$(adb shell pm path $pkg | tr -d '\r' | sed 's/^package://')
echo "== FACT installed APK sha256 $(adb shell su 0 sha256sum "$installed" | cut -d' ' -f1) signed file $(sha256sum "$SIGNED_APK" | cut -d' ' -f1)"
[ "$(adb shell su 0 sha256sum "$installed" | cut -d' ' -f1)" = "$(sha256sum "$SIGNED_APK" | cut -d' ' -f1)" ]
adb shell dumpsys package $pkg | grep -E 'versionCode|versionName' | sed 's/^ */== FACT /'
cd "$repo"
# Only the package name differs from the repository's gate: the delivered build
# has no test suffix.
sed -i "s/^PKG = 'es.codeoverdose.gym.timerqa'$/PKG = 'es.codeoverdose.gym'/" android/live-qa/run-doze-alarm.py
git diff --stat -- android/live-qa; git diff --numstat -- android/live-qa/run-doze-alarm.py | grep -qP '^1\t1\t'
python3 -B android/live-qa/doze-policy-preflight.py --current-job-window > "$work/window.json"
if [ "$MODE" = muestras ]; then
  adb logcat -b events -G 8M
  adb shell su 0 cat /proc/timer_list > "$work/first.txt"
  adb shell am instrument -w -e class es.codeoverdose.gym.SemillaEntregaTest#muestras $pkg.test/androidx.test.runner.AndroidJUnitRunner > "$work/seed.txt"
  grep -q 'OK (1 test)' "$work/seed.txt" || { grep -E 'Exception|Error|SemillaEntregaTest.kt|sample' "$work/seed.txt" | head -12; exit 1; }
  adb shell su 0 cat /proc/timer_list > "$work/last.txt"
  adb exec-out su 0 cat /data/data/$pkg/files/muestras.txt > "$work/rows.txt"
  adb shell logcat -b events -v threadtime -v epoch -v nsec -d -s device_idle_wake_from_idle:I > "$work/events.txt"
  python3 -B "$rig/alarma-muestras.py" "$repo" "$work/rows.txt" "$work/events.txt" "$work/first.txt" "$work/last.txt"
  exit 0
fi
if [ "$MODE" = larga ]; then
  export GYM_LOCAL_TIMER_SCENARIO=long-doze
  budget=$(python3 -c "import json,sys;print(json.load(open(sys.argv[1]))['initialBudgetSeconds'])" "$work/window.json")
  python3 -B android/live-qa/doze-policy-preflight.py --collect $serial --budget-seconds "$budget" > "$work/plan.json"
  seconds=$(python3 -c "import json,sys;print(json.load(open(sys.argv[1]))['proposedRestSeconds'])" "$work/plan.json")
  gate=(python3 -B android/live-qa/run-doze-alarm.py --serial $serial --private-plan "$work/plan.json")
else
  export GYM_LOCAL_TIMER_SCENARIO=ordinary-cold-alarm GYM_LOCAL_COLD_ALARM=disposable-api36-cold-180-only; seconds=180
  gate=(python3 -B android/live-qa/run-cold-alarm.py --serial $serial)
fi
gate+=(--private-job-window "$work/window.json" --private-fixture "$work/fixture.json" --private-delivery "$work/delivery.json")
adb shell am instrument -w -e segundos "$seconds" -e class es.codeoverdose.gym.SemillaEntregaTest#seed $pkg.test/androidx.test.runner.AndroidJUnitRunner > "$work/seed.txt"
grep -q 'OK (1 test)' "$work/seed.txt" || { grep -E 'Exception|Error|SemillaEntregaTest.kt' "$work/seed.txt" | head -12; exit 1; }
python3 -B "$rig/alarma.py" $serial "$repo" "$work" "$seconds" start
status=0; "${gate[@]}" --private-registration "$work/registration.txt" > "$work/host.json" || status=$?
python3 - "$work/host.json" <<'PY'
import json,sys
a=json.load(open(sys.argv[1]));t=a.get('timeline') or []
d=[r['rtcFromDueMs']-r['elapsedFromDueMs'] for r in t]
print('== FACT receipt',json.dumps({k:v for k,v in a.items() if k not in('timeline','venueProof','alarmActiveFromDueMs','activeVenueBefore','activeVenueAfter')},sort_keys=True))
print('== FACT samples',len(t),'asleep and closed until due',sum(r.get('deepState')=='IDLE' for r in t),'labels minus one',d.count(-1),'of',len(d))
PY
[ $status = 0 ]
python3 -B "$rig/alarma.py" $serial "$repo" "$work" "$seconds" inspect
"${gate[@]}" --post-inspection --private-app-proof "$work/proof.json" > "$work/inspection.json" || { cat "$work/inspection.json"; exit 1; }
python3 -c "import json,sys;a=json.load(open(sys.argv[1]));print('== FACT inspection',json.dumps(a,sort_keys=True))" "$work/inspection.json"
echo "== FACT delivered build alarm $MODE passed"
