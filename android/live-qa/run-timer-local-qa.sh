#!/usr/bin/env bash
# ONLY the separate local QA APK. Never launch the live real-service journey.
set -euo pipefail
umask 077
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}" "${GYM_LOCAL_TIMER_EVIDENCE:?}"
[[ ${FIRESTORE_EMULATOR_HOST:-} == 127.0.0.1:8189 && ${FIREBASE_AUTH_EMULATOR_HOST:-} == 127.0.0.1:9099 && ${GCLOUD_PROJECT:-} == demo-gym-sync ]]
private="$RUNNER_TEMP/gym-local-timer-private"
evidence="$GYM_LOCAL_TIMER_EVIDENCE"
navigation_mode=${GYM_LOCAL_TIMER_NAVIGATION:-physical}
scenario=${GYM_LOCAL_TIMER_SCENARIO:-integrated}
[[ "$scenario" == integrated || "$scenario" == default-focused || "$scenario" == long-doze || "$scenario" == long-doze-start-probe || "$scenario" == fixture-only || "$scenario" == normal-shadow || "$scenario" == ordinary-cold-alarm ]]
fixture_only_proved=0
shadow_proved=0
if [ "$scenario" = normal-shadow ]; then
    [[ "$navigation_mode" == physical && "${GYM_LOCAL_SHADOW_NORMAL:-}" == disposable-api36-shadow-normal ]]
else
    [[ -z "${GYM_LOCAL_SHADOW_NORMAL:-}" ]]
fi
if [ "$scenario" = fixture-only ]; then
    [[ "$navigation_mode" == physical && "${GYM_LOCAL_FIXTURE_ONLY:-}" == disposable-api36-fixture-only ]]
else
    [[ -z "${GYM_LOCAL_FIXTURE_ONLY:-}" ]]
fi
if [ "$scenario" = default-focused ]; then [[ "$navigation_mode" == accessibility-page ]]; fi
if [[ "$scenario" == long-doze || "$scenario" == long-doze-start-probe ]]; then
    [[ "$navigation_mode" == physical && "$GYM_LOCAL_DOZE_ALARM" == disposable-api36-demo-only ]]
fi
if [ "$scenario" = ordinary-cold-alarm ]; then
    [[ "$navigation_mode" == physical && "$GYM_LOCAL_DOZE_ALARM" == disposable-api36-demo-only && "${GYM_LOCAL_COLD_ALARM:-}" == disposable-api36-cold-180-only ]]
else
    [[ -z "${GYM_LOCAL_COLD_ALARM:-}" ]]
fi
if [ "$scenario" = long-doze-start-probe ]; then
    [[ "${GYM_LOCAL_DOZE_START_PROBE:-}" == disposable-api36-start-only ]]
else
    [[ -z "${GYM_LOCAL_DOZE_START_PROBE:-}" ]]
fi
[[ "$navigation_mode" == physical || "$navigation_mode" == accessibility-page ]]
mkdir -p "$private" "$evidence"
if [ "$scenario" != fixture-only ]; then
python3 - "$evidence/local-navigation-mode.json" "$navigation_mode" <<'PYNAV'
import json,sys
mode=sys.argv[2]
assert mode in ('physical','accessibility-page')
json.dump({'mode':mode,'alternateLocalOnly':mode=='accessibility-page'},open(sys.argv[1],'w'))
PYNAV
fi
pkg=es.codeoverdose.gym.timerqa
instrumentation="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
base=android/app/build/outputs/apk
local_apk="$base/timerLocalQa/app-timerLocalQa.apk"
test_apk="$base/androidTest/timerLocalQa/app-timerLocalQa-androidTest.apk"
aapt="$ANDROID_HOME/build-tools/35.0.0/aapt"
apksigner="$ANDROID_HOME/build-tools/35.0.0/apksigner"
bash android/live-qa/verify-local-offline-readiness.sh
bash android/live-qa/verify-local-modal-admission.sh
bash android/live-qa/verify-local-keyboard-admission.sh
bash android/live-qa/verify-physical-gap-admission.sh
python3 android/live-qa/check-physical-focus-diagnostic.py --self-test
python3 android/live-qa/validate-local-timer-evidence.py modal-self-test
python3 android/live-qa/validate-local-timer-evidence.py keyboard-self-test
python3 android/live-qa/validate-fixture-observation.py --self-test
if [ "$scenario" = normal-shadow ]; then
    python3 android/live-qa/validate-shadow-normal.py --self-test
    python3 android/live-qa/validate-compact-shadow.py --self-test
fi
# Fail before ANY Android mutation unless exactly one actual emulator is
# present. Pin every subsequent adb invocation and Python child to it.
device_list=$(adb devices)
serial=$(python3 - "$device_list" <<'PYDEVICE'
import re,sys
lines=[line.strip() for line in sys.argv[1].splitlines() if line.strip()]
assert len(lines)==2 and lines[0]=='List of devices attached'
match=re.fullmatch(r'(emulator-[0-9]+)\s+device',lines[1]);assert match is not None
print(match.group(1))
PYDEVICE
)
export ANDROID_SERIAL="$serial"
[ "$(adb get-serialno)" = "$serial" ]
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 36 ]
python3 android/live-qa/check-local-variant-artifacts.py --self-test
python3 android/live-qa/validate-offline-observation.py --self-test
python3 android/live-qa/check-local-variant-artifacts.py "$aapt" "$apksigner" "$base/debug/app-debug.apk" "$base/release/app-release-unsigned.apk" "$local_apk" "$test_apk" "$evidence/variant-isolation.json"
# Exact successful device lookup: an adb or package-manager error must not
# be mistaken for absence. Report only this filtered synthetic package check.
package_list=$(adb shell pm list packages "$pkg" | tr -d '\r')
if grep -Fxq "package:$pkg" <<< "$package_list" || grep -Fxq "package:$pkg.test" <<< "$package_list"; then
    echo 'Local QA package must not already exist on the disposable emulator.' >&2; exit 1
fi
original_size_state=$(adb shell wm size | tr -d '\r')
original_density_state=$(adb shell wm density | tr -d '\r')
original_font=$(adb shell settings get system font_scale | tr -d '\r')
original_size_override=$(printf '%s\n' "$original_size_state" | sed -n 's/^Override size: //p')
original_density_override=$(printf '%s\n' "$original_density_state" | sed -n 's/^Override density: //p')
original_airplane=$(adb shell settings get global airplane_mode_on | tr -d '\r')
[[ "$original_airplane" == 0 ]]
adb shell cmd wifi status | grep -qi 'enabled'
installed_app=0 installed_test=0 reversed_auth=0 reversed_firestore=0
restore_display() {
    local failed=0
    if [ -n "$original_size_override" ]; then adb shell wm size "$original_size_override" >/dev/null || failed=1
    else adb shell wm size reset >/dev/null || failed=1; fi
    if [ -n "$original_density_override" ]; then adb shell wm density "$original_density_override" >/dev/null || failed=1
    else adb shell wm density reset >/dev/null || failed=1; fi
    if [ "$original_font" = null ]; then adb shell settings delete system font_scale >/dev/null || failed=1
    else adb shell settings put system font_scale "$original_font" >/dev/null || failed=1; fi
    [ "$(adb shell wm size | tr -d '\r')" = "$original_size_state" ] || failed=1
    [ "$(adb shell wm density | tr -d '\r')" = "$original_density_state" ] || failed=1
    [ "$(adb shell settings get system font_scale | tr -d '\r')" = "$original_font" ] || failed=1
    return "$failed"
}
finish() {
    local primary=$? failed=0 display=0 network=0 reverse=0 apps=0
    trap - EXIT
    restore_display || { failed=1; display=1; }
    adb shell cmd connectivity airplane-mode disable >/dev/null || network=1
    adb shell svc wifi enable >/dev/null || network=1
    [ "$(adb shell settings get global airplane_mode_on | tr -d '\r')" = 0 ] || network=1
    adb shell cmd wifi status | grep -qi 'enabled' || network=1
    if [ "$reversed_auth" = 1 ]; then adb reverse --remove tcp:9099 >/dev/null || reverse=1; fi
    if [ "$reversed_firestore" = 1 ]; then adb reverse --remove tcp:8189 >/dev/null || reverse=1; fi
    if [ "$installed_test" = 1 ]; then adb uninstall "$pkg.test" >/dev/null || apps=1; fi
    if [ "$installed_app" = 1 ]; then adb uninstall "$pkg" >/dev/null || apps=1; fi
    [ "$(adb get-state)" = device ] || apps=1
    local remaining_packages remaining_reverse
    if remaining_packages=$(adb shell pm list packages "$pkg" | tr -d '\r'); then
        if grep -Fxq "package:$pkg" <<< "$remaining_packages" || grep -Fxq "package:$pkg.test" <<< "$remaining_packages"; then apps=1; fi
    else apps=1; fi
    if remaining_reverse=$(adb reverse --list); then
        if grep -Eq 'tcp:(9099|8189)( |$)' <<< "$remaining_reverse"; then reverse=1; fi
    else reverse=1; fi
    [ "$network" = 0 ] && [ "$reverse" = 0 ] && [ "$apps" = 0 ] || failed=1
    python3 - "$evidence/local-device-teardown.json" "$primary" "$display" "$network" "$reverse" "$apps" <<'PY' || failed=1
import json,sys
json.dump({'primaryExit':int(sys.argv[2]),'displayRestored':sys.argv[3]=='0','networkSettingsRestored':sys.argv[4]=='0',
    'onlyOwnReversePortsRemoved':sys.argv[5]=='0','onlyDisposableVariantUninstalled':sys.argv[6]=='0','localVenueOnly':True},open(sys.argv[1],'w'))
PY
    if [ "$scenario" = fixture-only ] && [ "$primary" = 0 ] && [ "$failed" = 0 ]; then
        if [ "$fixture_only_proved" != 1 ]; then
            failed=1
        else
            python3 - "$evidence/local-fixture-only.json" <<'PYFIXDONE' || failed=1
import json,sys
json.dump({'schemaVersion':1,'scenario':'fixture-only','guardPassed':True,'fixturePassed':True,
    'offlinePassed':True,'originalPeerHashVerified':True,'deviceTeardownVerified':True,
    'uiJourneyExecuted':False,'timerJourneyExecuted':False,'localVenueOnly':True},open(sys.argv[1],'w'))
PYFIXDONE
        fi
    fi
    if [ "$scenario" = normal-shadow ] && [ "$primary" = 0 ] && [ "$failed" = 0 ]; then
        if [ "$shadow_proved" != 1 ]; then
            failed=1
        else
            python3 - "$evidence/local-normal-shadow-only.json" "$evidence/native-local-compact-shadow.json" "$evidence/native-local-compact-cleanup.json" <<'PYSHADOWDONE' || failed=1
import json,sys
compact_verified=all(json.load(open(p))['stage']=='verified' for p in sys.argv[2:4]);assert compact_verified
json.dump({'schemaVersion':1,'scenario':'normal-shadow','layoutProducerVerified':True,'legacyNormalValidatorPassed':True,
    'shadowActionsVerified':True,'compactKeyboardJourneyVerified':compact_verified,'peerOriginalUnchanged':True,'preparedCaptureAbsent':True,'deviceTeardownVerified':True,
    'notIntegratedAcceptance':True,'localVenueOnly':True},open(sys.argv[1],'w'))
PYSHADOWDONE
        fi
    fi
    if [ "$primary" -ne 0 ]; then exit "$primary"; fi
    exit "$failed"
}
trap finish EXIT
# This runner is disposable; reverse only previously unused exact local ports.
reverse_before=$(adb reverse --list)
if grep -Eq 'tcp:(9099|8189)( |$)' <<< "$reverse_before"; then echo 'Local ports already in use.' >&2; exit 1; fi
adb reverse --no-rebind tcp:9099 tcp:9099 >/dev/null; reversed_auth=1
adb reverse --no-rebind tcp:8189 tcp:8189 >/dev/null; reversed_firestore=1
reverse_after=$(adb reverse --list)
grep -q 'tcp:9099 tcp:9099' <<< "$reverse_after"
grep -q 'tcp:8189 tcp:8189' <<< "$reverse_after"
node tests/firestore/timer-local-seed.mjs
adb install "$local_apk" >/dev/null; installed_app=1
adb install "$test_apk" >/dev/null; installed_test=1
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
adb shell appops set "$pkg" SCHEDULE_EXACT_ALARM allow
pull_file() {
    local name="$1" destination="$2"
    adb exec-out run-as "$pkg" cat "files/$name" > "$destination"
    test -s "$destination"
}
pull_if_present() {
    if adb shell run-as "$pkg" test -f "files/$1"; then pull_file "$1" "$2"; fi
}
single_owned_pid() {
    local value
    value=$(adb shell pidof "$pkg" | tr -d '\r')
    [[ "$value" =~ ^[1-9][0-9]*$ ]]
    printf '%s\n' "$value"
}
doze_remaining_seconds() {
    python3 -B android/live-qa/doze-policy-preflight.py --remaining-job-window "$private/doze-job-window.json"
}
phase() {
    local method="$1" test_class="$2" raw="$private/$1.raw" status=0
    local -a navigation_args=() instrument_args=()
    if { [ "$method" = verifyTimerRealClock ] || [ "$method" = verifyTimerDefaultFocused ]; } && [ "$navigation_mode" = accessibility-page ]; then
        navigation_args=(-e gymLocalNavigationMode accessibility-page)
    fi
    if [[ "$method" == verifyTimerDefaultFocused || "$method" == verifyTimerDefaultFocusedPersistence ]]; then
        navigation_args+=(-e gymLocalTimerScenario default-focused)
    fi
    if [ "$test_class" = NativeNormalShadowJourneyTest ]; then
        [[ "$scenario" == normal-shadow && "$method" == verifyTimerNormalProbe ]]
        navigation_args+=(-e gymLocalTimerScenario normal-shadow)
    elif [[ "$scenario" == normal-shadow && "$method" == verifyTimerNormalProbe ]]; then
        return 1
    fi
    if [ "$test_class" = NativeCompactShadowJourneyTest ]; then
        [[ "$scenario" == normal-shadow && ( "$method" == verifyMissingAlertNotice || "$method" == verifyCompactShadow || "$method" == verifyCompactShadowCleanup ) ]]
        navigation_args+=(-e gymLocalTimerScenario compact-shadow)
    fi
    if [[ "$method" == startLocalDozeAlarm || "$method" == verifyLocalDozeDelivery || "$method" == discardLocalDozeFixture || "$method" == cancelLocalDozeStartProbe ]]; then
        [[ ( "$scenario" == long-doze || "$scenario" == long-doze-start-probe || "$scenario" == ordinary-cold-alarm ) && "$doze_duration" =~ ^[0-9]+$ ]]
        case "$method" in
            verifyLocalDozeDelivery|discardLocalDozeFixture) [[ "$scenario" == long-doze || "$scenario" == ordinary-cold-alarm ]] ;;
            cancelLocalDozeStartProbe) [[ "$scenario" == long-doze-start-probe ]] ;;
        esac
        # Android 16's default instrumentation lifecycle force-stops the target
        # on start AND finish, cancelling the observed alarm/notification.
        # Attach only to the independently observed already-running PID.
        [[ "$expected_doze_pid" =~ ^[1-9][0-9]*$ && "$(single_owned_pid)" == "$expected_doze_pid" ]]
        navigation_args+=(-e gymLocalDozeScenario long-alarm -e gymLocalDozeDuration "$doze_duration" -e gymLocalDozeExpectedPid "$expected_doze_pid")
        if [ "$scenario" = long-doze-start-probe ]; then navigation_args+=(-e gymLocalDozeStartProbe true); fi
        if [ "$scenario" = ordinary-cold-alarm ]; then
            [[ "$doze_duration" == 180 ]]
            navigation_args+=(-e gymLocalColdAlarm true)
        fi
        instrument_args+=(--no-restart)
    fi
    if [ "${#instrument_args[@]}" -ne 0 ]; then
        # The long-only phases consume the original job window (not a renewed
        # alarm reservation). Leave enough time for scoped discard/teardown;
        # the terminal 60s reserve is already outside the window.
        local remaining reserve limit
        remaining=$(doze_remaining_seconds)
        case "$method" in
            startLocalDozeAlarm) reserve=$((doze_duration + doze_post_reserve)) ;;
            verifyLocalDozeDelivery) reserve=120 ;;
            discardLocalDozeFixture|cancelLocalDozeStartProbe) reserve=60 ;;
            *) return 1 ;;
        esac
        limit=$((remaining - reserve - 5))
        (( limit > 0 ))
        if [ "$scenario" = ordinary-cold-alarm ] && (( limit > 120 )); then limit=120; fi
        timeout --foreground --signal=TERM --kill-after=5 "${limit}s" adb shell am instrument "${instrument_args[@]}" -w -e gymLocalTimerQa demo-gym-sync-local-only "${navigation_args[@]}" -e class "es.codeoverdose.gym.$test_class#$method" "$instrumentation" > "$raw" 2>&1 || status=$?
    else
        adb shell am instrument "${instrument_args[@]}" -w -e gymLocalTimerQa demo-gym-sync-local-only "${navigation_args[@]}" -e class "es.codeoverdose.gym.$test_class#$method" "$instrumentation" > "$raw" 2>&1 || status=$?
    fi
    if [ "${#instrument_args[@]}" -ne 0 ]; then
        # Do not let a runner silently replace the process, even on failure.
        if [ "$(single_owned_pid)" != "$expected_doze_pid" ]; then status=1; fi
    fi
    # Never copy raw instrument text or the credential file into evidence,
    # including when auth/signup/setup fails before a fixture is readable.
    python3 android/live-qa/pre-fixture-diagnostic.py "$raw" "$evidence/$method-status.json" "$method" "$status" 0 0 -1 -1 -1
    python3 - "$evidence/$method-status.json" "$raw" <<'PY'
import json,sys
from pathlib import Path
p=Path(sys.argv[1]);a=json.loads(p.read_text());raw=Path(sys.argv[2]).read_text(errors='replace')
a['stage']='local-instrumentation-result';a['oneTestPassed']='OK (1 test)' in raw and 'FAILURES!!!' not in raw and 'INSTRUMENTATION_FAILED' not in raw and a['instrumentExit']==0
p.write_text(json.dumps(a,sort_keys=True,indent=2)+'\n')
PY
    case "$method" in
        guardLocalTransport) pull_if_present local-timer-guard.json "$evidence/local-timer-guard.json" ;;
        prepareLocalTimerFixture)
            pull_if_present local-timer-fixture.json "$evidence/local-timer-fixture.json"
            # Never upload partial or unvalidated fixture observations.
            test ! -e "$private/local-timer-fixture-observation.json"
            test ! -e "$evidence/local-timer-fixture-observation.json"
            pull_if_present local-timer-fixture-observation.json "$private/local-timer-fixture-observation.json"
            fixture_status=$(python3 - "$evidence/$method-status.json" <<'PYFIXSTATUS'
import json,sys
value=json.load(open(sys.argv[1]))['oneTestPassed'];assert type(value) is bool
print('pass' if value else 'fail')
PYFIXSTATUS
)
            if [ -f "$private/local-timer-fixture-observation.json" ]; then
                python3 android/live-qa/validate-fixture-observation.py "$private/local-timer-fixture-observation.json" "$fixture_status"
                mv "$private/local-timer-fixture-observation.json" "$evidence/local-timer-fixture-observation.json"
            else
                [[ "$fixture_status" == fail ]]
            fi ;;
        verifyLocalOfflineTransport)
            pull_if_present local-timer-offline-model.json "$evidence/local-timer-offline-model.json"
            # Stage untrusted/possibly partial bytes privately. The always-
            # upload evidence directory must never contain a rejected receipt.
            test ! -e "$private/local-timer-offline-observation.json"
            test ! -e "$evidence/local-timer-offline-observation.json"
            pull_if_present local-timer-offline-observation.json "$private/local-timer-offline-observation.json"
            if [ -f "$private/local-timer-offline-observation.json" ]; then
                python3 android/live-qa/validate-offline-observation.py "$private/local-timer-offline-observation.json"
                mv "$private/local-timer-offline-observation.json" "$evidence/local-timer-offline-observation.json"
            else
                python3 - "$evidence/$method-status.json" <<'PYOBS'
import json,sys
assert json.load(open(sys.argv[1]))['oneTestPassed'] is False,'Passing local offline phase requires its observation receipt.'
PYOBS
            fi ;;
        verifyTimerMultiSet|verifyTimerRealClock|verifyTimerSessionCleanup)
            for name in native-live-qa-timer-multi.json native-live-qa-timer-long.png native-live-qa-timer-running.png native-live-qa-timer-paused.png native-live-qa-timer-expired.png native-live-qa-timer-resumed.png native-live-qa-timer-cleanup.json native-live-qa-timer-layout-failure.json native-live-qa-timer-layout-failure.png native-live-qa-timer-real-failure.png; do
                pull_if_present "$name" "$evidence/$name"
            done ;;
        verifyTimerDefaultFocused|verifyTimerDefaultFocusedPersistence)
            for name in native-local-default-focused.json native-local-default-persistence.json; do
                pull_if_present "$name" "$evidence/$name"
            done ;;
        verifyTimerNormalProbe)
            for name in native-live-qa-timer-normal-probe.json native-live-qa-timer-normal-probe-running.png native-live-qa-timer-normal-probe-failure.png; do
                pull_if_present "$name" "$evidence/$name"
            done
            if [ "$test_class" = NativeNormalShadowJourneyTest ]; then
                test ! -e "$private/native-local-normal-shadow.json"
                test ! -e "$evidence/native-local-normal-shadow.json"
                pull_if_present native-local-normal-shadow.json "$private/native-local-normal-shadow.json"
                test ! -e "$private/native-local-normal-shadow-start-failure.json"
                test ! -e "$evidence/native-local-normal-shadow-start-failure.json"
                pull_if_present native-local-normal-shadow-start-failure.json "$private/native-local-normal-shadow-start-failure.json"
            fi ;;
        verifyMissingAlertNotice|verifyCompactShadow|verifyCompactShadowCleanup)
            for name in native-local-missing-alert.json native-local-compact-shadow.json native-local-compact-shadow-failure.png native-local-compact-cleanup.json; do
                pull_if_present "$name" "$evidence/$name"
            done ;;
        startLocalDozeAlarm|verifyLocalDozeDelivery|discardLocalDozeFixture|cancelLocalDozeStartProbe)
            # Never publish the private rest generation, owner or fixture.
            ;;
        *) return 1 ;;
    esac
    # Same verdict. On failure only, repeat in the job log the already redacted
    # public status plus closed stage words; never raw output or fixture data.
    python3 - "$evidence" "$method" <<'PY'
import json,re,sys
from pathlib import Path
root,method=Path(sys.argv[1]),sys.argv[2]
status=json.loads((root/f'{method}-status.json').read_text())
if status['oneTestPassed'] is not True:
    # Only closed stage, fact and class names are read here. The word shape is a
    # second barrier: it stops UUIDs, digits and most ids, not every letter run.
    word=re.compile(r'(?=.{1,64}$)(?:[a-z]+(?:-(?:[a-z]+|[0-9]{1,3}))*|[a-zA-Z]{1,40})');reports={}
    for name in ('native-live-qa-timer-multi.json','native-live-qa-timer-normal-probe.json','native-local-default-focused.json',
                 'native-local-default-persistence.json','native-live-qa-timer-cleanup.json','native-local-missing-alert.json','native-local-compact-shadow.json'):
        try:value=json.loads((root/name).read_text())
        except (OSError,ValueError):continue
        reports[name]={k:value[k] for k in ('stage','failedAt','failureType') if type(value.get(k)) is str and word.fullmatch(value[k])}
        facts=value.get('lastKeyboardFacts')
        if type(facts) is dict and len(facts)<=24 and all(word.fullmatch(k) and type(v) is bool for k,v in facts.items()):reports[name]['facts']=facts
        # Last page movement of the old accessibility navigation: its fixed
        # names with booleans and numbers only, no node text or identifiers.
        moves=[]
        def walk(node):
            if type(node) is dict:
                if type(node.get('actualPageMovement')) is dict:moves.append(node['actualPageMovement'])
                for child in node.values():walk(child)
            elif type(node) is list:
                for child in node:walk(child)
        walk(value)
        if moves:reports[name]['lastPageMovement']={k:v for k,v in moves[-1].items() if word.fullmatch(k) and
            (type(v) in (bool,int) or type(v) is list and len(v)==4 and all(type(x) is int for x in v))}
    print('Redacted local phase diagnostic: '+json.dumps({'phase':method,'status':status,'reports':reports},sort_keys=True))
    raise SystemExit('Local Android instrumentation phase failed; isolated evidence retained.')
PY
}
phase guardLocalTransport LocalTimerFixtureTest
phase prepareLocalTimerFixture LocalTimerFixtureTest
phase verifyLocalOfflineTransport LocalTimerFixtureTest
pull_file native-live-qa-fixture.json "$private/account.json"
pull_file native-live-qa-expected.json "$private/original.json"
python3 - "$evidence" "$private/account.json" "$private/original.json" <<'PY'
import json,pathlib,re,sys,uuid
try:
    root=pathlib.Path(sys.argv[1]);a=json.load(open(sys.argv[2]));original=json.load(open(sys.argv[3]))
    assert re.fullmatch(r'gym-android-pilot-[a-f0-9]{32}@example\.invalid',a['email']) and re.fullmatch(r'[A-Za-z0-9_-]{20,128}',a['uid'])
    assert str(uuid.UUID(a['capture']))==a['capture'] and str(uuid.UUID(a['routine']))==a['routine'] and original['captureId']==a['capture']
    for filename,keys in [('local-timer-guard.json',['strictLocalRoutes','wrongRoutesDeniedBeforeOpen','redirectsAndProxyDisabled','loopbackOnlyCleartext','defaultTransportDeniedBeforeOpen','localVenue']),
        ('local-timer-fixture.json',['actualLocalAuth','demoTokenScope','originalSessionConfirmed','originalHashVerified','queueEmpty','localVenue']),
        ('local-timer-offline-model.json',['actualAndroidNetworkAbsent','localAuthAndFirestoreDeniedBeforeConnection','realLocalServicesRestored','localTransportModelNotLiveRadioProof'])]:
        report=json.loads((root/filename).read_text());assert all(report[k] is True for k in keys)
except Exception:
    raise SystemExit('Local fixture/guard evidence did not match its exact contract')
PY
original_id=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["capture"])' "$private/account.json")
NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$original_id" > "$evidence/local-original-read.json"
python3 - "$private/original.json" "$evidence/local-original-read.json" <<'PY'
import json,sys
a,b=[json.load(open(p)) for p in sys.argv[1:]]
assert b['actualLocalAuth'] is True and a['fieldsHash']==b['fieldsHash']
PY
# Fixture-only is a distinct local diagnostic. All preceding installed
# guard, actual demo Auth/Firestore, offline/restoration and independent
# peer original-hash checks are unchanged. EXIT verifies disposable cleanup.
if [ "$scenario" = fixture-only ]; then
    fixture_only_proved=1
    exit 0
fi
# Separate manual long alarm, start-marker-only or ordinary cold diagnostic; no normal/compact substitute.
if [[ "$scenario" == long-doze || "$scenario" == long-doze-start-probe || "$scenario" == ordinary-cold-alarm ]]; then
    python3 -B android/live-qa/test-doze-policy-preflight.py
    python3 -B android/live-qa/test-doze-venue.py
    python3 -B android/live-qa/test-doze-alarm.py
    # One actual remaining 100-minute manual job reservation, including all
    # build/boot/fixture setup already elapsed and 60s terminal cleanup reserve.
    # The private paired wall+monotonic anchor remains the same in every phase.
    python3 -B android/live-qa/doze-policy-preflight.py --current-job-window > "$private/doze-job-window.json"
    read -r doze_budget doze_post_reserve < <(python3 - "$private/doze-job-window.json" <<'PYWINDOW'
import json,sys
x=json.load(open(sys.argv[1]));b=x['initialBudgetSeconds'];r=x['postDueReserveSeconds']
assert type(b) is int and 900<=b<=6000 and type(r) is int and r==240
print(b,r)
PYWINDOW
)
    if [ "$scenario" = ordinary-cold-alarm ]; then
        python3 -B android/live-qa/test-cold-alarm.py
        doze_duration=180
        # The short route never admits a long Doze plan for a short duration.
        (( $(doze_remaining_seconds) > doze_duration + doze_post_reserve + 60 ))
    else
    python3 -B android/live-qa/doze-policy-preflight.py --collect "$serial" --budget-seconds "$doze_budget" > "$private/doze-plan.json"
    doze_duration=$(python3 - "$private/doze-plan.json" <<'PYDURATION'
import json,sys
x=json.load(open(sys.argv[1]));d=x['proposedRestSeconds'];assert type(d) is int and 180<=d<=86400
print(d)
PYDURATION
)
    fi
    # Earlier prep uses ordinary instrumentation, which finishes by stopping
    # the app. Launch the normal Activity exactly once BEFORE any rest exists.
    adb shell "if pidof $pkg >/dev/null; then exit 42; else code=\$?; test \"\$code\" -eq 1; fi"
    adb shell am start -W -n "$pkg/es.codeoverdose.gym.MainActivity" > "$private/doze-activity-start.raw"
    grep -Fxq 'Status: ok' "$private/doze-activity-start.raw"
    expected_doze_pid=$(single_owned_pid)
    phase startLocalDozeAlarm LongLocalDozeJourneyTest
    pull_file native-local-doze-private.json "$private/doze-alarm.json"
    pull_file native-local-doze-registration.txt "$private/doze-registration.txt"
    python3 - "$private/doze-alarm.json" "$expected_doze_pid" <<'PYDOZEPID'
import json,sys
assert json.load(open(sys.argv[1]))['startProcess']==int(sys.argv[2])
PYDOZEPID
    if [ "$scenario" = long-doze-start-probe ]; then
        # The SAME actual scheduled long-rest fixture and budget, then only
        # read-only registration/live start-marker admission. Never reach the
        # long host's sleep/unplug/kill/force/delivery path in this scenario.
        probe_status=0
        python3 -B android/live-qa/run-doze-alarm.py --serial "$serial" \
          --private-plan "$private/doze-plan.json" --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
          --private-delivery "$private/doze-host-delivery.json" --private-registration "$private/doze-registration.txt" \
          --start-probe > "$evidence/local-doze-start-probe-host.json" || probe_status=$?
        # START was accepted. Even when the read-only marker probe fails,
        # attempt only independently guarded same-starting-PID cancellation.
        # A lost identity fails closed and standard disposable EXIT teardown
        # remains distinct from scoped cancellation evidence.
        phase cancelLocalDozeStartProbe LocalTimerFixtureTest
        pull_file native-local-doze-start-cleanup.json "$private/doze-start-cleanup.json"
        python3 -B android/live-qa/run-doze-alarm.py --serial "$serial" \
          --private-plan "$private/doze-plan.json" --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
          --private-delivery "$private/doze-host-delivery.json" --post-start-probe-cleanup \
          --private-app-proof "$private/doze-start-cleanup.json" > "$evidence/local-doze-start-probe-cleanup.json"
        NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$original_id" > "$evidence/local-original-after.json"
        python3 - "$evidence" <<'PYPROBEORIGINAL'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1])
assert json.loads((root/'local-original-after.json').read_text())==json.loads((root/'local-original-read.json').read_text())
PYPROBEORIGINAL
        (( probe_status == 0 ))
        printf '%s\n' 'Local synthetic actual long-rest start marker and scoped cancellation completed; no Doze or alarm delivery proof.'
        exit 0
    fi
    if [ "$scenario" = ordinary-cold-alarm ]; then
        python3 -B android/live-qa/run-cold-alarm.py --serial "$serial" \
          --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
          --private-delivery "$private/doze-host-delivery.json" --private-registration "$private/doze-registration.txt" > "$evidence/local-cold-alarm-host.json"
    else
    # Only this host phase normally kills the old process and observes
    # actual idle/prewake/delivery; no Activity launch after registration.
    python3 -B android/live-qa/run-doze-alarm.py --serial "$serial" \
      --private-plan "$private/doze-plan.json" --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
      --private-delivery "$private/doze-host-delivery.json" --private-registration "$private/doze-registration.txt" > "$evidence/local-doze-host.json"
    fi
    expected_doze_pid=$(python3 - "$private/doze-host-delivery.json" <<'PYPOSTPID'
import json,sys
p=json.load(open(sys.argv[1]))['receiverPid'];assert type(p) is int and p>0
print(p)
PYPOSTPID
)
    # Inspect the already-delivered notification without launching Activity,
    # restarting the receiver process or discarding before the post bracket.
    phase verifyLocalDozeDelivery LocalTimerFixtureTest
    pull_file native-local-doze-delivery.json "$private/doze-delivery.json"
    if [ "$scenario" = ordinary-cold-alarm ]; then
        python3 -B android/live-qa/run-cold-alarm.py --serial "$serial" \
          --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
          --private-delivery "$private/doze-host-delivery.json" --post-inspection \
          --private-app-proof "$private/doze-delivery.json" > "$evidence/local-cold-alarm-inspection.json"
    else
    python3 -B android/live-qa/run-doze-alarm.py --serial "$serial" \
      --private-plan "$private/doze-plan.json" --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
      --private-delivery "$private/doze-host-delivery.json" --post-inspection \
      --private-app-proof "$private/doze-delivery.json" > "$evidence/local-doze-inspection.json"
    fi
    # Scoped cleanup only after inspection proves the same live receiver PID,
    # exact unchanged active notification and persisted state.
    phase discardLocalDozeFixture LocalTimerFixtureTest
    pull_file native-local-doze-cleanup.json "$private/doze-cleanup.json"
    if [ "$scenario" = ordinary-cold-alarm ]; then
        python3 -B android/live-qa/run-cold-alarm.py --serial "$serial" \
          --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
          --private-delivery "$private/doze-host-delivery.json" --post-cleanup \
          --private-app-proof "$private/doze-cleanup.json" > "$evidence/local-cold-alarm-cleanup.json"
    else
    python3 -B android/live-qa/run-doze-alarm.py --serial "$serial" \
      --private-plan "$private/doze-plan.json" --private-job-window "$private/doze-job-window.json" --private-fixture "$private/doze-alarm.json" \
      --private-delivery "$private/doze-host-delivery.json" --post-cleanup \
      --private-app-proof "$private/doze-cleanup.json" > "$evidence/local-doze-cleanup.json"
    fi
    NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$original_id" > "$evidence/local-original-after.json"
    python3 - "$evidence" <<'PYORIGINAL'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1])
assert json.loads((root/'local-original-after.json').read_text())==json.loads((root/'local-original-read.json').read_text())
PYORIGINAL
    if [ "$scenario" = ordinary-cold-alarm ]; then
        printf '%s\n' 'Local ordinary 180-second cold alarm journey completed; no Doze/prewake or release acceptance.'
    else
        printf '%s\n' 'Local synthetic actual long-alarm journey completed; inspect exact raw receipts and teardown, not live/release acceptance.'
    fi
    exit 0
fi
# Same existing strict layout preparation, same actual normal and compact
# clock test methods. No baseline/historical or remote-service claim.
adb shell wm density 160
adb shell wm size 320x640
adb shell settings put system font_scale 1.5
phase verifyTimerMultiSet NativeLiveJourneyTest
python3 android/live-qa/validate-local-timer-evidence.py layout "$evidence"
if [ "$scenario" = normal-shadow ]; then
    # Same actual layout producer and frozen private prepared draft. This
    # independent actual normal-screen shadow never substitutes the mandatory
    # old normal+compact/integrated journey and never changes product data.
    restore_display
    adb shell am force-stop "$pkg"
    adb shell "if pidof $pkg >/dev/null; then exit 42; else code=\$?; test \"\$code\" -eq 1; fi"
    for name in native-live-qa-timer-normal-probe.json native-live-qa-timer-normal-probe-running.png native-live-qa-timer-normal-probe-failure.png native-local-normal-shadow.json native-local-normal-shadow-start-failure.json; do
        test ! -e "$evidence/$name"
        adb shell run-as "$pkg" test ! -e "files/$name"
    done
    set +e
    ( trap - EXIT; set -e; phase verifyTimerNormalProbe NativeNormalShadowJourneyTest )
    shadow_exit=$?
    set -e
    python3 android/live-qa/validate-local-timer-evidence.py normal "$evidence" "$shadow_exit"
    # Only the actual failed shadow, with original cleanup validation, can
    # publish this bounded redacted start-readiness observation. It is not
    # success evidence and cannot affect the original nonzero verdict.
    if [ -f "$private/native-local-normal-shadow-start-failure.json" ]; then
        [[ "$shadow_exit" != 0 ]]
        python3 android/live-qa/validate-shadow-normal.py --start-readiness-failure "$evidence" "$private/native-local-normal-shadow-start-failure.json"
        mv "$private/native-local-normal-shadow-start-failure.json" "$evidence/native-local-normal-shadow-start-failure.json"
    fi
    # The original normal validator can accept verified cleanup on failure.
    # This independent gate cannot: any nonzero actual instrumentation is red.
    [[ "$shadow_exit" == 0 ]]
    pull_file native-live-qa-timer-prepared.json "$private/shadow-prepared.json"
    prepared_id=$(python3 - "$private/account.json" "$private/original.json" "$private/shadow-prepared.json" <<'PYPREPARED'
import json,sys,uuid
try:
    account,original,prepared=[json.load(open(p)) for p in sys.argv[1:]]
    value=prepared['captureId'];assert str(uuid.UUID(value))==value and value!=account['capture']
    assert prepared['originalHash']==original['fieldsHash']
    print(value)
except Exception:
    raise SystemExit('Normal shadow private prepared identity did not match fixture')
PYPREPARED
)
    NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$original_id" > "$evidence/local-original-after.json"
    NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" absent "$prepared_id" > "$evidence/local-shadow-prepared-absent.json"
    python3 android/live-qa/validate-shadow-normal.py "$evidence" "$private/native-local-normal-shadow.json"
    mv "$private/native-local-normal-shadow.json" "$evidence/native-local-normal-shadow.json"
    python3 - "$evidence/local-shadow-provenance.json" <<'PYSHADOWPROVENANCE'
import json,os,re,subprocess,sys
git=lambda *args:subprocess.check_output(['git',*args],text=True).strip()
head,tree=git('rev-parse','HEAD'),git('rev-parse','HEAD^{tree}')
assert re.fullmatch('[a-f0-9]{40}',head) and re.fullmatch('[a-f0-9]{40}',tree) and head==os.environ['GITHUB_SHA']
assert re.fullmatch('[0-9]+',os.environ['GITHUB_RUN_ID']) and re.fullmatch('[0-9]+',os.environ['GITHUB_RUN_ATTEMPT'])
json.dump({'schemaVersion':1,'head':head,'tree':tree,'run':os.environ['GITHUB_RUN_ID'],'attempt':os.environ['GITHUB_RUN_ATTEMPT'],
    'scenario':'normal-shadow','producer':'NativeNormalShadowJourneyTest','layoutProducer':'NativeLiveJourneyTest.verifyTimerMultiSet'},open(sys.argv[1],'w'))
PYSHADOWPROVENANCE
    # Independent 320dp/150% keyboard journey on the restored prepared draft.
    # Own class, processes, receipt and web read. It adds to every older gate.
    for name in native-local-missing-alert.json native-local-compact-shadow.json native-local-compact-shadow-failure.png native-local-compact-expected.json native-local-compact-cleanup.json; do
        test ! -e "$evidence/$name"
        adb shell run-as "$pkg" test ! -e "files/$name"
    done
    adb shell wm density 160
    adb shell wm size 320x640
    adb shell settings put system font_scale 1.5
    adb shell am force-stop "$pkg"
    adb shell "if pidof $pkg >/dev/null; then exit 42; else code=\$?; test \"\$code\" -eq 1; fi"
    # First with notifications really revoked: the screen itself must say so.
    adb shell pm revoke "$pkg" android.permission.POST_NOTIFICATIONS
    phase verifyMissingAlertNotice NativeCompactShadowJourneyTest
    adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
    adb shell am force-stop "$pkg"
    phase verifyCompactShadow NativeCompactShadowJourneyTest
    pull_file native-local-compact-expected.json "$private/compact-expected.json"
    NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$prepared_id" > "$evidence/local-compact-web-read.json"
    python3 - "$private/compact-expected.json" "$private/original.json" "$prepared_id" "$evidence/local-compact-web-read.json" <<'PYCOMPACTPEER'
import json,re,sys
expected,original=[json.load(open(p)) for p in sys.argv[1:3]];web=json.load(open(sys.argv[4]))
if not (expected['captureId']==sys.argv[3] and expected['originalHash']==original['fieldsHash'] and
        re.fullmatch('[a-f0-9]{64}',expected['fieldsHash']) and web=={'fieldsHash':expected['fieldsHash'],'actualLocalAuth':True}):
    raise SystemExit('Compact shadow web read did not match the exact saved workout')
PYCOMPACTPEER
    adb shell am force-stop "$pkg"
    phase verifyCompactShadowCleanup NativeCompactShadowJourneyTest
    NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" absent "$prepared_id" > "$evidence/local-compact-web-absent.json"
    NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$original_id" > "$evidence/local-original-after.json"
    python3 android/live-qa/validate-compact-shadow.py "$evidence"
    restore_display
    shadow_proved=1
    exit 0
fi
if [ "$scenario" = default-focused ]; then
    # Explicit separate focused diagnostic only. Integrated acceptance below
    # remains unchanged; focused success cannot certify that gate.
    adb shell am force-stop "$pkg"
    adb shell "if pidof $pkg >/dev/null; then exit 42; else code=\$?; test \"\$code\" -eq 1; fi"
    phase verifyTimerDefaultFocused NativeRealTimerJourneyTest
    adb shell am force-stop "$pkg"
    adb shell "if pidof $pkg >/dev/null; then exit 42; else code=\$?; test \"\$code\" -eq 1; fi"
    phase verifyTimerDefaultFocusedPersistence NativeRealTimerJourneyTest
    NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$original_id" > "$evidence/local-original-after.json"
    python3 android/live-qa/validate-local-timer-evidence.py default-focused "$evidence"
    printf '%s\n' 'Focused local default and force-stop persistence only; NOT integrated, live, upgrade or physical acceptance.'
    exit 0
fi
restore_display
adb shell am force-stop "$pkg"
adb shell "if pidof $pkg >/dev/null; then exit 42; else code=\$?; test \"\$code\" -eq 1; fi"
for name in native-live-qa-timer-normal-probe.json native-live-qa-timer-normal-probe-running.png native-live-qa-timer-normal-probe-failure.png; do
    test ! -e "$evidence/$name"
    adb shell run-as "$pkg" test ! -e "files/$name"
done
set +e
( trap - EXIT; set -e; phase verifyTimerNormalProbe NativeRealTimerJourneyTest )
normal_exit=$?
set -e
python3 android/live-qa/validate-local-timer-evidence.py normal "$evidence" "$normal_exit"
adb shell wm density 160
adb shell wm size 320x640
adb shell settings put system font_scale 1.5
adb shell am force-stop "$pkg"
adb shell "if pidof $pkg >/dev/null; then exit 42; else code=\$?; test \"\$code\" -eq 1; fi"
phase verifyTimerRealClock NativeRealTimerJourneyTest
if [ "$navigation_mode" = accessibility-page ]; then
    python3 android/live-qa/validate-local-timer-evidence.py compact-accessibility "$evidence"
else
    python3 android/live-qa/validate-local-timer-evidence.py compact "$evidence"
fi
restore_display
pull_file native-live-qa-timer-expected.json "$private/timer-expected.json"
added_id=$(python3 - "$private/account.json" "$private/timer-expected.json" "$private/original.json" <<'PY'
import json,re,sys,uuid
try:
    fixture,added,original=[json.load(open(p)) for p in sys.argv[1:]]
    value=added['captureId'];assert str(uuid.UUID(value))==value and value!=fixture['capture']
    assert added['originalHash']==original['fieldsHash'] and re.fullmatch('[a-f0-9]{64}',added['fieldsHash'])
except Exception:
    raise SystemExit('Local added session identity did not match the prepared fixture')
print(value)
PY
)
NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$added_id" > "$evidence/web-timer-read.json"
python3 - "$private/timer-expected.json" "$evidence/web-timer-read.json" <<'PY'
import json,sys
a,b=[json.load(open(p)) for p in sys.argv[1:]]
assert b['actualLocalAuth'] is True and a['fieldsHash']==b['fieldsHash']
PY
adb shell input keyevent KEYCODE_HOME
python3 - "$pkg" "$evidence/timer-process-restart.json" <<'PY'
import json,subprocess,sys,time
pkg=sys.argv[1];assert pkg=='es.codeoverdose.gym.timerqa';deadline=time.monotonic()+45;attempts=0
while time.monotonic()<deadline:
    subprocess.run(['adb','shell','am','kill',pkg],check=True,capture_output=True);attempts+=1;time.sleep(.3)
    if not subprocess.run(['adb','shell','pidof',pkg],capture_output=True,text=True).stdout.strip():
        json.dump({'normalKillObservedProcessAbsent':True,'normalKillAttempts':attempts},open(sys.argv[2],'w'));break
    time.sleep(.7)
else:raise SystemExit('No normal local QA process death observed')
PY
phase verifyTimerSessionCleanup NativeLiveJourneyTest
NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" absent "$added_id" > "$evidence/web-timer-absent.json"
NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 node android/live-qa/timer-local-peer.mjs "$private/account.json" read "$original_id" > "$evidence/local-original-after.json"
python3 android/live-qa/validate-local-timer-evidence.py cleanup "$evidence"
python3 - "$evidence" <<'PY'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1]);assert json.loads((root/'local-original-after.json').read_text())==json.loads((root/'local-original-read.json').read_text())
PY
[ "$normal_exit" -eq 0 ] || { echo 'Normal local diagnostic failed; compact evidence is separate.' >&2; exit 1; }
if [ "$navigation_mode" = accessibility-page ]; then
    printf '%s\n' 'Local-only normal physical + compact accessibility-page timer diagnostics passed (not physical compact, live-service or shipped upgrade acceptance).'
else
    printf '%s\n' 'Local-only real Android normal and compact timer diagnostics passed (not live-service or shipped upgrade acceptance).'
fi
