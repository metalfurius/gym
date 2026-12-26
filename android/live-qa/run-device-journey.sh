#!/usr/bin/env bash
set -euo pipefail
sdk="${ANDROID_HOME:?ANDROID_HOME required}"
evidence="${GYM_DEVICE_QA_EVIDENCE:?External evidence directory required}"
private="${RUNNER_TEMP:?RUNNER_TEMP required}/gym-native-private"
mkdir -p "$evidence" "$private"
chmod 700 "$private"
build_tools="$sdk/build-tools/35.0.0"
test_apk=android/app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
candidate=android/app/build/outputs/apk/release/app-release.apk
baseline="$private/baseline.apk"
"$build_tools/zipalign" -f -P 16 4 "$GYM_BASELINE_UNSIGNED_APK" "$private/baseline-aligned.apk"
"$build_tools/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --out "$baseline" "$private/baseline-aligned.apk"
adb install "$baseline"
adb install "$test_apk"
adb shell pm grant es.codeoverdose.gym android.permission.POST_NOTIFICATIONS
adb shell appops set es.codeoverdose.gym SCHEDULE_EXACT_ALARM allow
run_phase() {
    local method="$1"
    local log="$evidence/$method.txt"
    local raw="$private/$method.raw.txt"
    adb shell am instrument -w -e gymLiveQa isolated-gymm-178fb -e class "es.codeoverdose.gym.NativeLiveJourneyTest#$method" es.codeoverdose.gym.test/androidx.test.runner.AndroidJUnitRunner > "$raw" 2>&1 || true
    adb root > /dev/null
    adb wait-for-device
    adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-fixture.json "$private/account.json" > /dev/null
    chmod 600 "$private/account.json"
    python3 - "$private/account.json" "$raw" "$log" <<'PY'
import json,re,sys
config=json.load(open(sys.argv[1]));text=open(sys.argv[2]).read()
for key in ['password','email']:
    if config.get(key):text=text.replace(config[key],'[REDACTED]')
text=re.sub(r'eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+','[REDACTED_TOKEN]',text)
open(sys.argv[3],'w').write(text)
PY
    python3 - "$log" <<'PY'
import sys
s=open(sys.argv[1]).read()
if 'OK (1 test)' not in s or 'FAILURES!!!' in s or 'INSTRUMENTATION_FAILED' in s:
    raise SystemExit('Installed APK journey failed; see its isolated test report.')
PY
}
run_phase prepareBaseline
adb root
adb wait-for-device
adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-fixture.json "$private/account.json"
chmod 600 "$private/account.json"
adb install -r "$candidate"
adb shell am kill es.codeoverdose.gym
adb shell dumpsys battery unplug
adb shell dumpsys deviceidle force-idle
python3 - "$private/account.json" "$evidence/cold-alarm.json" <<'PY'
import json,re,subprocess,sys,time
fixture=json.load(open(sys.argv[1]));due=fixture['dueEpoch'];end=time.monotonic()+150
assert fixture['email'].startswith('gym-android-pilot-') and fixture['email'].endswith('@example.invalid')
while time.monotonic()<end:
    text=subprocess.check_output(['adb','shell','dumpsys','notification','--noredact'],text=True)
    for block in text.split('NotificationRecord(')[1:]:
        if 'pkg=es.codeoverdose.gym' not in block[:500] or not re.search(r'\bid=42\b',block[:500]):continue
        # NotificationRecord.dump on current Android exposes mUpdateTimeMs,
        # initialized from StatusBarNotification.postTime (creation can be older).
        field='mUpdateTimeMs'
        stamp=re.search(r'\bmUpdateTimeMs=(\d+)',block)
        if not stamp:
            field='postTime';stamp=re.search(r'\bpostTime=(\d+)',block)
        if stamp and int(stamp.group(1))>=due:
            result={'package':'es.codeoverdose.gym','id':42,'sourceField':field,'postTime':int(stamp.group(1)),'lateMs':int(stamp.group(1))-due}
            assert 0<=result['lateMs']<=5000,'Cold alarm missed timing target'
            json.dump(result,open(sys.argv[2],'w'));raise SystemExit(0)
    time.sleep(1)
raise SystemExit('No cold offline notification delivered after APK upgrade')
PY
adb push "$evidence/cold-alarm.json" /data/local/tmp/gym-cold-alarm-observed.json
adb shell dumpsys deviceidle unforce
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
run_phase verifyUpgradeAndSync
adb root
adb wait-for-device
session_id=$(python3 - "$private/account.json" <<'PY'
import json,sys,uuid
value=json.load(open(sys.argv[1]))['capture'];uuid.UUID(value);print(value)
PY
)
node android/live-qa/web-peer.mjs "$private/account.json" read "$session_id" > "$evidence/web-read.json"
node android/live-qa/web-peer.mjs "$private/account.json" edit "$session_id" 'Web APK QA' > "$evidence/web-edit.json"
run_phase verifyWebEditAndCleanup
adb root
adb wait-for-device
adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-result.json "$evidence/installed-result.json"
adb shell dumpsys battery reset
printf '%s\n' 'Installed release APK, 0.1 upgrade, offline cold/repeated alarms and real web round trip passed.'
