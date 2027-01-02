#!/usr/bin/env bash
set -euo pipefail
sdk="${ANDROID_HOME:?ANDROID_HOME required}"
evidence="${GYM_DEVICE_QA_EVIDENCE:?External evidence directory required}"
private="${RUNNER_TEMP:?RUNNER_TEMP required}/gym-native-private"
mkdir -p "$evidence" "$private"
chmod 700 "$private"
python3 android/live-qa/pre-fixture-diagnostic.py --self-test
build_tools="$sdk/build-tools/35.0.0"
test_apk=android/app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
candidate=android/app/build/outputs/apk/release/app-release.apk
baseline="$private/baseline.apk"
"$build_tools/zipalign" -f -P 16 4 "$GYM_BASELINE_UNSIGNED_APK" "$private/baseline-aligned.apk"
"$build_tools/apksigner" sign --ks "${GYM_QA_KEYSTORE:?Explicit ephemeral QA key required}" --ks-key-alias androiddebugkey --ks-pass pass:android --out "$baseline" "$private/baseline-aligned.apk"
adb install "$baseline"
adb install "$test_apk"
python3 - "$baseline" "$candidate" "$test_apk" "$build_tools/apksigner" "$evidence/apk-metadata.json" <<'PY'
import hashlib,json,os,re,subprocess,sys
result={'workflowSha':os.environ['GITHUB_SHA'],'workflowRun':os.environ['GITHUB_RUN_ID'],'artifacts':{}}
for label,path in zip(['baseline','candidate','instrumentation'],sys.argv[1:4]):
    check=subprocess.check_output([sys.argv[4],'verify','--print-certs',path],text=True)
    cert=re.search(r'Signer #1 certificate SHA-256 digest: ([a-f0-9]{64})',check).group(1)
    result['artifacts'][label]={'sha256':hashlib.sha256(open(path,'rb').read()).hexdigest(),'certificateSha256':cert}
assert len({x['certificateSha256'] for x in result['artifacts'].values()})==1
result['device']={key:subprocess.check_output(['adb','shell','getprop',prop],text=True).strip() for key,prop in [('api','ro.build.version.sdk'),('release','ro.build.version.release'),('fingerprint','ro.build.fingerprint')]}
assert result['device']['api']=='36'
json.dump(result,open(sys.argv[5],'w'),indent=2)
PY
adb shell pm grant es.codeoverdose.gym android.permission.POST_NOTIFICATIONS
adb shell appops set es.codeoverdose.gym SCHEDULE_EXACT_ALARM allow
run_phase() {
    local method="$1"
    local log="$evidence/$method.txt"
    local raw="$private/$method.raw.txt"
    local test_class=es.codeoverdose.gym.NativeLiveJourneyTest
    if [ "$method" = prepareBaseline ]; then test_class=es.codeoverdose.gym.NativeBaselineJourneyTest; fi
    if [ "$method" = verifyTimerRealClock ] || [ "$method" = verifyTimerNormalProbe ]; then test_class=es.codeoverdose.gym.NativeRealTimerJourneyTest; fi
    local instrument_exit=0 adb_root_exit=0 adb_wait_exit=-1 fixture_check_exit=-1 fixture_pull_exit=-1 fixture_parse_exit=-1
    # The long compact clock journey scrolls the list one accessibility page at
    # a time, exactly as its local gate. Every tap is still a real injected one.
    local -a navigation=()
    if [ "$method" = verifyTimerRealClock ]; then navigation=(-e gymLocalNavigationMode accessibility-page); fi
    adb shell am instrument -w -e gymLiveQa isolated-gymm-178fb "${navigation[@]}" -e class "$test_class#$method" es.codeoverdose.gym.test/androidx.test.runner.AndroidJUnitRunner > "$raw" 2>&1 || instrument_exit=$?
    adb root > /dev/null || adb_root_exit=$?
    if [ "$adb_root_exit" -eq 0 ]; then
        adb_wait_exit=0
        adb wait-for-device || adb_wait_exit=$?
    fi
    if [ "$adb_wait_exit" -eq 0 ]; then
        fixture_check_exit=0
        adb shell test -f /data/user/0/es.codeoverdose.gym/files/native-live-qa-fixture.json || fixture_check_exit=$?
    fi
    if [ "$fixture_check_exit" -eq 0 ]; then
        fixture_pull_exit=0
        adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-fixture.json "$private/account.json" > /dev/null || fixture_pull_exit=$?
    fi
    if [ "$fixture_pull_exit" -eq 0 ]; then
        chmod 600 "$private/account.json"
        fixture_parse_exit=0
        # Only the dedicated synthetic fixture can authorize redaction and
        # further phases. Never print an unreadable/invalid fixture.
        python3 - "$private/account.json" <<'PYFIXTURE' || fixture_parse_exit=$?
import json,re,sys
try:
    config=json.load(open(sys.argv[1]))
    assert isinstance(config,dict) and re.fullmatch(r'gym-android-pilot-[a-f0-9]{32}@example\.invalid',config.get('email',''))
    assert isinstance(config.get('password'),str) and config['password']
except (OSError,ValueError,TypeError,AssertionError):
    raise SystemExit(1)
PYFIXTURE
    fi
    if [ "$fixture_parse_exit" -ne 0 ]; then
        # Raw instrumentation output may contain credentials, even when the
        # fixture is missing or unreadable. Export only fixed allowlist
        # indicators; never fall back to the raw log and never upgrade.
        python3 android/live-qa/pre-fixture-diagnostic.py "$raw" "$evidence/$method-pre-fixture.json" "$method" "$instrument_exit" "$adb_root_exit" "$adb_wait_exit" "$fixture_check_exit" "$fixture_pull_exit" "$fixture_parse_exit"
        echo "Installed QA fixture unavailable; see allowlisted diagnostic." >&2
        return 1
    fi
    # This report contains only synthetic booleans, timing and UI geometry.
    # Keep completed phases even when a later installed assertion fails.
    if [ "$method" != verifyTimerRealClock ] && [ "$method" != verifyTimerNormalProbe ] && adb shell test -f /data/user/0/es.codeoverdose.gym/files/native-live-qa-progress.json; then
        adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-progress.json "$evidence/progress-$method.json" > /dev/null
    fi
    if [ "$method" = verifyCompactHomeEntry ]; then
        for name in native-live-qa-compact.json native-live-qa-compact-home.png native-live-qa-compact-workout.png native-live-qa-compact-set.png native-live-qa-compact-set.json; do
            if adb shell test -f "/data/user/0/es.codeoverdose.gym/files/$name"; then
                adb pull "/data/user/0/es.codeoverdose.gym/files/$name" "$evidence/$name" > /dev/null
            fi
        done
    fi
    if [ "$method" = verifyCompactChrome ]; then
        for name in native-live-qa-chrome.json native-live-qa-compact-dark.png native-live-qa-compact-light.png native-live-qa-compact-en-dark.png native-live-qa-compact-en-light.png; do
            if adb shell test -f "/data/user/0/es.codeoverdose.gym/files/$name"; then
                adb pull "/data/user/0/es.codeoverdose.gym/files/$name" "$evidence/$name" > /dev/null
            fi
        done
    fi
    if [ "$method" = verifyUpgradeAndSync ]; then
        for name in native-live-qa-default-chrome.json native-live-qa-default-dark.png native-live-qa-default-light.png native-live-qa-default-en-dark.png native-live-qa-default-en-light.png native-live-qa-default-set.png native-live-qa-default-set.json native-live-qa-default-rest-active.png native-live-qa-default-rest-active.json; do
            if adb shell test -f "/data/user/0/es.codeoverdose.gym/files/$name"; then
                adb pull "/data/user/0/es.codeoverdose.gym/files/$name" "$evidence/$name" > /dev/null
            fi
        done
    fi
    if [ "$method" = verifyNormalEnglishCrono ]; then
        for name in native-live-qa-en-crono.json native-live-qa-en-crono-fields.png native-live-qa-en-crono-dialog.png native-live-qa-en-crono-running.png native-live-qa-en-crono-paused.png native-live-qa-en-crono-failure.png; do
            if adb shell test -f "/data/user/0/es.codeoverdose.gym/files/$name"; then
                adb pull "/data/user/0/es.codeoverdose.gym/files/$name" "$evidence/$name" > /dev/null
            fi
        done
    fi
    if [ "$method" = verifyTimerMultiSet ] || [ "$method" = verifyTimerRealClock ] || [ "$method" = verifyTimerSessionCleanup ]; then
        for name in native-live-qa-timer-multi.json native-live-qa-timer-long.png native-live-qa-timer-running.png native-live-qa-timer-paused.png native-live-qa-timer-expired.png native-live-qa-timer-resumed.png native-live-qa-timer-cleanup.json native-live-qa-timer-layout-failure.json native-live-qa-timer-layout-failure.png native-live-qa-timer-real-failure.png; do
            if adb shell test -f "/data/user/0/es.codeoverdose.gym/files/$name"; then
                adb pull "/data/user/0/es.codeoverdose.gym/files/$name" "$evidence/$name" > /dev/null
            fi
        done
    fi
    if [ "$method" = verifyTimerNormalProbe ]; then
        for name in native-live-qa-timer-normal-probe.json native-live-qa-timer-normal-probe-running.png native-live-qa-timer-normal-probe-failure.png; do
            if adb shell test -f "/data/user/0/es.codeoverdose.gym/files/$name"; then
                adb pull "/data/user/0/es.codeoverdose.gym/files/$name" "$evidence/$name" > /dev/null || return 1
            fi
        done
    fi
    python3 - "$private/account.json" "$raw" "$log" <<'PY'
import json,re,sys
config=json.load(open(sys.argv[1]));text=open(sys.argv[2]).read()
for key in ['password','email']:
    if config.get(key):text=text.replace(config[key],'[REDACTED]')
text=re.sub(r'eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+','[REDACTED_TOKEN]',text)
open(sys.argv[3],'w').write(text)
PY
    python3 - "$log" "$instrument_exit" "$method" <<'PY'
import re,sys
s=open(sys.argv[1]).read()
if int(sys.argv[2]) != 0 or 'OK (1 test)' not in s or 'FAILURES!!!' in s or 'INSTRUMENTATION_FAILED' in s:
    # Only the phase, failure classes and source lines: never a message, which
    # could name the account. A red live run must explain itself in its log.
    kinds=list(dict.fromkeys(re.findall(r'\b[a-z][\w.]*\.([A-Z]\w{2,60}(?:Exception|Error|Failure|Changed|Conflict))\b',s)))[:4]
    lines=list(dict.fromkeys(re.findall(r'\((Native\w{1,60}Test\.kt:\d{1,5})\)',s)))[:10]
    print('Closed installed failure:',sys.argv[3],kinds,lines,file=sys.stderr)
    raise SystemExit('Installed APK journey failed; see its isolated test report.')
PY
}
run_phase prepareBaseline
adb root
adb wait-for-device
adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-fixture.json "$private/account.json"
chmod 600 "$private/account.json"
adb install -r "$candidate"
adb shell pidof es.codeoverdose.gym > "$evidence/pid-before-kill.txt" || true
python3 - "$evidence/process-observation.json" "$private/account.json" <<'PY'
import json,subprocess,sys,time
due=json.load(open(sys.argv[2]))['dueEpoch'];end=time.monotonic()+45;attempts=0;absent=None
while time.monotonic()<end:
    # Package replacement receivers can briefly keep the process important.
    # Normal am kill only kills eligible background processes; never force-stop.
    # Its own package-replaced broadcast can also start it again after a first
    # kill, so it must then stay absent for eight seconds without another one.
    if absent is None:
        subprocess.run(['adb','shell','am','kill','es.codeoverdose.gym'],check=True,capture_output=True)
        attempts+=1;time.sleep(.3)
    p=subprocess.run(['adb','shell','pidof','es.codeoverdose.gym'],capture_output=True,text=True)
    if p.stdout.strip():absent=None
    elif absent is None:absent=time.monotonic()
    if absent is not None and time.monotonic()-absent>=8:
        now=int(subprocess.check_output(['adb','shell','date','+%s'],text=True).strip())*1000
        assert due-now>=15000,'Insufficient cold observation window before alarm'
        json.dump({'absentAfterKill':True,'normalKillAttempts':attempts,'coldWindowMs':due-now},open(sys.argv[1],'w'));break
    time.sleep(.7)
else:raise SystemExit('Target process still running after normal am kill')
PY
adb shell dumpsys battery unplug
adb shell dumpsys deviceidle force-idle
python3 - "$private/account.json" "$evidence/cold-alarm.json" "$evidence/process-observation.json" <<'PY'
import json,re,subprocess,sys,time
fixture=json.load(open(sys.argv[1]));due=fixture['dueEpoch'];end=time.monotonic()+150
assert fixture['email'].startswith('gym-android-pilot-') and fixture['email'].endswith('@example.invalid')
while time.monotonic()<end:
    now=int(subprocess.check_output(['adb','shell','date','+%s'],text=True).strip())*1000
    p=subprocess.run(['adb','shell','pidof','es.codeoverdose.gym'],capture_output=True,text=True)
    if p.stdout.strip() and now<due-2000:
        process=json.load(open(sys.argv[3]));process['unexpectedEarlyPid']=[int(x) for x in p.stdout.split()]
        json.dump(process,open(sys.argv[3],'w'))
        raise SystemExit('Target process restarted before the alarm delivery window; cold condition not established')
    text=subprocess.check_output(['adb','shell','dumpsys','notification','--noredact'],text=True)
    active=re.search(r'^  Notification List:\s*\n(.*?)(?=^  \S|\Z)',text,re.M|re.S)
    blocks=active.group(1).split('NotificationRecord(')[1:] if active else []
    for block in blocks:
        if not re.search(r'\bpkg=es\.codeoverdose\.gym(?:\s|,|\))',block[:500]) or not re.search(r'\bid=42\b',block[:500]):continue
        # NotificationRecord.dump on current Android exposes mUpdateTimeMs,
        # initialized from StatusBarNotification.postTime (creation can be older).
        field='mUpdateTimeMs'
        stamp=re.search(r'\bmUpdateTimeMs=(\d+)',block)
        if not stamp:
            field='postTime';stamp=re.search(r'\bpostTime=(\d+)',block)
        if stamp and int(stamp.group(1))>=due:
            result={'package':'es.codeoverdose.gym','id':42,'sourceField':field,'postTime':int(stamp.group(1)),'lateMs':int(stamp.group(1))-due}
            assert 0<=result['lateMs']<=5000,'Cold alarm missed timing target'
            p=subprocess.run(['adb','shell','pidof','es.codeoverdose.gym'],capture_output=True,text=True)
            assert p.stdout.strip(),'No target process observed after cold alarm'
            process=json.load(open(sys.argv[3]));assert process['absentAfterKill']
            process['pidAfterAlarm']=[int(x) for x in p.stdout.split()]
            json.dump(process,open(sys.argv[3],'w'))
            json.dump(result,open(sys.argv[2],'w'));raise SystemExit(0)
    time.sleep(1)
raise SystemExit('No cold offline notification delivered after APK upgrade')
PY
adb push "$evidence/cold-alarm.json" /data/local/tmp/gym-cold-alarm-observed.json
adb shell dumpsys deviceidle unforce
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
# Separate real-renderer accessibility phase. Restore the exact original
# display/font overrides before the main second-alarm timing journey.
original_size_state=$(adb shell wm size | tr -d '\r')
original_density_state=$(adb shell wm density | tr -d '\r')
original_font=$(adb shell settings get system font_scale | tr -d '\r')
original_size_override=$(printf '%s\n' "$original_size_state" | sed -n 's/^Override size: //p')
original_density_override=$(printf '%s\n' "$original_density_state" | sed -n 's/^Override density: //p')
restore_display() {
    local failed=0
    local report="${1:-display-restoration.json}"
    if [ -n "$original_size_override" ]; then adb shell wm size "$original_size_override" > /dev/null || failed=1
    else adb shell wm size reset > /dev/null || failed=1; fi
    if [ -n "$original_density_override" ]; then adb shell wm density "$original_density_override" > /dev/null || failed=1
    else adb shell wm density reset > /dev/null || failed=1; fi
    if [ "$original_font" = null ]; then adb shell settings delete system font_scale > /dev/null || failed=1
    else adb shell settings put system font_scale "$original_font" > /dev/null || failed=1; fi
    local restored_size_state restored_density_state restored_font
    restored_size_state=$(adb shell wm size | tr -d '\r') || failed=1
    restored_density_state=$(adb shell wm density | tr -d '\r') || failed=1
    restored_font=$(adb shell settings get system font_scale | tr -d '\r') || failed=1
    [ "$restored_size_state" = "$original_size_state" ] || failed=1
    [ "$restored_density_state" = "$original_density_state" ] || failed=1
    [ "$restored_font" = "$original_font" ] || failed=1
    python3 - "$evidence/$report" "$original_size_state" "$original_density_state" "$original_font" "$restored_size_state" "$restored_density_state" "$restored_font" "$failed" <<'PY' || failed=1
import json,sys
before=dict(zip(['size','density','fontScale'],sys.argv[2:5]))
after=dict(zip(['size','density','fontScale'],sys.argv[5:8]))
json.dump({'original':before,'restored':after,'displayConfigurationRestored':sys.argv[8]=='0'},open(sys.argv[1],'w'),indent=2)
PY
    return "$failed"
}
trap restore_display EXIT
adb shell wm density 160
adb shell wm size 320x640
adb shell settings put system font_scale 1.5
run_phase verifyCompactChrome
run_phase verifyCompactHomeEntry
python3 - "$evidence" <<'PY'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1]);a=json.loads((root/'native-live-qa-compact.json').read_text())
assert a['workoutFrameCommitted'] is True and set(a['actualWorkoutTextBounds'])=={'Entrenamiento','70'}
assert a['backTargetGeometryVerified'] is True and min(a['backTargetWidthDp'],a['backTargetHeightDp'])>=48
assert (root/'native-live-qa-compact-workout.png').stat().st_size>0
PY
if restore_display; then trap - EXIT; else trap - EXIT; exit 1; fi
run_phase verifyUpgradeAndSync
adb root
adb wait-for-device
adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-expected.json "$evidence/frozen-offline-intent.json"
adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-result.json "$evidence/installed-result-before-web.json"
python3 - "$evidence/installed-result-before-web.json" <<'PYBACK'
import json,sys
a=json.load(open(sys.argv[1]));assert a['backSingleTapVerified'] is True and min(a['backTargetWidthDp'],a['backTargetHeightDp'])>=48
PYBACK
# Add the real EN/light diagnostic only after original cold/warm/save evidence.
# The original web comparison and cleanup still run unchanged on success.
run_phase verifyNormalEnglishCrono
python3 - "$evidence" <<'PY'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1]);prefix='native-live-qa-en-crono'
a=json.loads((root/(prefix+'.json')).read_text())
assert a['stage']=='verified'
for key in ['originalSavedSessionVerified','typedFieldsVerified','newUnsavedCapture','actualDialogFocused','rawAndVmTimerVerified','directDefaultStart','activeRowCounterFullLayout','pausedStableRealSecond','resumeNewGenerationVerified','cancelledRawAndVm','preservedCaptureAndValues','realDiscardVerified','preferencesRestoredByUi','restDurationRestored','originalSavedSessionAndQueueUnchanged','networkRestored','actualFieldsFrameCommitted','actualImeWindowAbsent','interactiveWindowsFlagsRestored']:
    assert a[key] is True,key
assert set(a['actualFieldTextBounds'])=={'Workout','12,5','8'}
if a['backForVisibleIme']:
    assert a['backDownInjected'] is True and a['backUpInjected'] is True
    before=a['imeBeforeBack']
    assert all(before[k] is True for k in ['appVisible','imePresent','imeVisible','imeInsetsVisible']) and before['visibleImeBounds']
else:
    assert a['backDownInjected'] is None and a['backUpInjected'] is None
assert a['imeAfter']=={'appVisible':True,'imePresent':False,'imeVisible':False,'imeInsetsVisible':False,'visibleImeBounds':[]}
for suffix in ['fields','dialog','running','paused']:
    assert (root/(prefix+'-'+suffix+'.png')).stat().st_size>0,suffix
PY
# New normal-flow compact timer gate. The original frozen offline intent
# and all earlier six logical phases retain independent evidence. This phase
# uses the same synthetic owner; its additional saved record is read through
# the web peer and removed through the native durable queue before old web QA.
trap 'restore_display display-restoration-timer.json' EXIT
adb shell wm density 160
adb shell wm size 320x640
adb shell settings put system font_scale 1.5
run_phase verifyTimerMultiSet
python3 - "$evidence" <<'PYTIMERLAYOUT'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1]);a=json.loads((root/'native-live-qa-timer-multi.json').read_text())
assert a['stage']=='layout-verified'
for key in ['originalSessionVerified','longCounterTextFit','longActiveRowTextFit','activeRowCounterWidthStable','counterWidthKeepsControlsStable','defaultEditDidNotChangeActiveRest','layoutOnlyCapturePreserved','preparatoryTimerCancelled']:
    assert a[key] is True,key
assert (root/'native-live-qa-timer-long.png').stat().st_size>0
PYTIMERLAYOUT
# The preparatory rest is cancelled and the exact unsent synthetic capture
# committed. First, add a separate ordinary 411dp/100% real-clock diagnostic.
# It MUST restore the same exact disposable local prepared capture before
# compact runs; a red diagnostic never turns the aggregate gate green.
# Neither private handoff contents nor the raw fixture are evidence exports.
restore_display display-restoration-normal-probe.json
adb shell am force-stop es.codeoverdose.gym
adb shell 'if pidof es.codeoverdose.gym >/dev/null; then exit 42; else code=$?; test "$code" -eq 1; fi'
# One fresh normal receipt only; never continue with stale cleanup proof.
for name in native-live-qa-timer-normal-probe.json native-live-qa-timer-normal-probe-running.png native-live-qa-timer-normal-probe-failure.png; do
    test ! -e "$evidence/$name"
    adb shell test ! -e "/data/user/0/es.codeoverdose.gym/files/$name"
done
# Invoke the existing fail-fast function in a standalone subshell. An
# invocation in an if/|| list would suppress errexit inside the function.
# Keep the parent's display-restoration trap, not a subshell EXIT trap.
set +e
( trap - EXIT; set -e; run_phase verifyTimerNormalProbe )
normal_probe_exit=$?
set -e
python3 - "$evidence" "$normal_probe_exit" <<'PYNORMALPROBE'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1]);exit_code=int(sys.argv[2])
a=json.loads((root/'native-live-qa-timer-normal-probe.json').read_text())
layout=json.loads((root/'native-live-qa-timer-multi.json').read_text())
assert a['normalDiagnostic'] is True and a['screenWidthDp']==411 and a['fontScale']==1
assert a['testProcess']==layout['testProcess'] and a['realTestProcess']!=layout['testProcess'] and layout['stage']=='layout-verified'
for key in ['cleanupVerified','preparedHashRestored','serializedDraftRestored','originalFilesRoutineQueueUnchanged','ownerSettingsRestored','rawVmAbsentAndDraftRestored','interactiveWindowFlagsRestored','networkRestored']:
    assert a[key] is True,key
if exit_code==0:
    assert a['stage']=='normal-probe-verified' and a['normalProbePassed'] is True
    for key in ['ordinaryRecomposerVenue','samePreparedCapture','homeResumePhysicalTap','noScrollToBanner','realCancelVerified']:
        assert a[key] is True,key
    assert a['distinctVisibleSeconds']>=5 and len(set(x['visibleRemaining'] for x in a['sampledSeconds']))>=5
    assert a['noPostStartTestSwipe'] is True
    anchor=a['anchorAfterStart'];assert all(anchor[k] is True for k in ['sameOwnedGeneration','sameListGeometry','actualFullRow','minimalShiftMatches','withoutTestSwipe'])
    assert 0<=anchor['elapsedMs']<=5000 and abs(anchor['observedCorrectionPx']-anchor['minimalCorrectionPx'])<=2
    assert len(a['directStartPins'])==1
    pin=a['directStartPins'][0]
    assert pin['set']==1 and pin['duration']==12 and pin['sameGeneration'] is True and 0<=pin['afterRawVmToPinMs']<=1000
    previous=None; last_change=None
    for sample in a['sampledSeconds']:
        assert max(0,sample['expectedMin']-1)<=sample['visibleRemaining']<=sample['expectedMax']+1
        assert abs(sample['visibleActiveRowRemaining']-sample['visibleRemaining'])<=1
        assert sample['visibleRemaining']>0 and all(sample[k] is True for k in ['rawGenerationMatches','rawOwnerCaptureMatches','vmGenerationMatches','resumedOwnedWorkout'])
        tick=sample['highElapsedMs']; shown=sample['visibleRemaining']
        if previous is None:last_change=tick
        else:
            assert 0<=previous[0]-shown<=1 and 0<=tick-previous[1]<=1500
            if shown!=previous[0]:last_change=tick
            else:assert tick-last_change<=1500
        previous=(shown,tick)
    assert 'running' in a['committedRealFrames'] and (root/'native-live-qa-timer-normal-probe-running.png').stat().st_size>0
else:
    assert a['stage']=='normal-probe-failed-clean' and a['normalProbePassed'] is False
PYNORMALPROBE
# The in-app fixture restoration and fresh-process preflight must both
# prove the same prepared hash before the unchanged full compact gate.
adb shell wm density 160
adb shell wm size 320x640
adb shell settings put system font_scale 1.5
adb shell am force-stop es.codeoverdose.gym
adb shell 'if pidof es.codeoverdose.gym >/dev/null; then exit 42; else code=$?; test "$code" -eq 1; fi'
run_phase verifyTimerRealClock
python3 - "$evidence" <<'PYTIMER'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1]);a=json.loads((root/'native-live-qa-timer-multi.json').read_text())
assert a['stage']=='verified' and a['screenWidthDp']==320 and a['fontScale']==1.5
normal=json.loads((root/'native-live-qa-timer-normal-probe.json').read_text())
assert a['normalDiagnostic'] is False and a['realTestProcess']!=normal['realTestProcess']
for key in ['originalSessionVerified','longCounterTextFit','longActiveRowTextFit','activeRowCounterWidthStable','counterWidthKeepsControlsStable','defaultEditDidNotChangeActiveRest','layoutOnlyCapturePreserved','preparatoryTimerCancelled','ordinaryRecomposerVenue','samePreparedCapture','noScrollToBanner','oneObservedAlert','threeDistinctSetStarts','sameDefaultTwoStarts','changedDefaultAppliedNextOnly','previousMeasuredRetained','unrelatedRemovalPreservedTimer','lockLauncherReentry','imeCounterVisible','invalidSavePreservedTimer','overrideDidNotChangeDefault','actualMultiSetSave','originalHashUnchanged','newSessionQueueEmpty']:
    assert a[key] is True,key
assert a['distinctVisibleSeconds']>=5 and len(set(x['visibleRemaining'] for x in a['sampledSeconds']))>=5
assert a['noPostStartTestSwipe'] is True
anchor=a['anchorAfterStart'];assert all(anchor[k] is True for k in ['sameOwnedGeneration','sameListGeometry','actualFullRow','minimalShiftMatches','withoutTestSwipe'])
# Same rule as the local accessibility gate: a page may already leave the row
# visible. One real positive correction is still required at the very end,
# after the synthetic records have been removed.
assert anchor['minimalCorrectionPx']>=0 and 0<=anchor['elapsedMs']<=5000 and abs(anchor['observedCorrectionPx']-anchor['minimalCorrectionPx'])<=2
assert a['localAnchorEvidenceKind']==('positive-correction' if anchor['minimalCorrectionPx']>0 else 'interior-already-visible')
assert a['localNavigationVenue']=='platform-accessibility-page' and a['noPostStartTestNavigation'] is True
# 14, 10, the refused 501 and its correction, each typed once as a person.
assert a['installedPersonInputs']==4
moves=a['localAccessibilityProofs'];assert 0<len(moves)==a['localAccessibilityActionCount']<=84
assert all(m[k] is True for m in moves for k in ['sameAppWindowList','sameOwnerGeneration','sameCapture','imeClear','actionAccepted','actualMovement','settled'])
assert not any(m[k] for m in moves for k in ['crossedOppositeEdge','passedVisibleTarget','wrongDirection'])
assert [x['set'] for x in a['directStartPins']]==[1,2,3]
assert [x['duration'] for x in a['directStartPins']]==[12,12,10]
for pin in a['directStartPins']:
    assert pin['sameGeneration'] is True and 0<=pin['afterRawVmToPinMs']<=1000
    assert pin['startToPinMs']>=pin['afterRawVmToPinMs']
assert a['committedRealFrames']==['running','paused','expired','resumed']
assert a['pauseStableRealMs']>=2200 and a['expiryRemaining']==0 and a['measuredOverrunSeconds']>12 and 0<=a['alertLateMs']<=5000
assert len(a['savedMeasuredRests'])==3
for sample in a['sampledSeconds']:
    assert max(0,sample['expectedMin']-1)<=sample['visibleRemaining']<=sample['expectedMax']+1
    assert abs(sample['visibleActiveRowRemaining']-sample['visibleRemaining'])<=1
for suffix in ['long','running','paused','expired','resumed']:
    assert (root/('native-live-qa-timer-'+suffix+'.png')).stat().st_size>0,suffix
PYTIMER
if restore_display display-restoration-timer.json; then trap - EXIT; else trap - EXIT; exit 1; fi
adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-timer-expected.json "$private/timer-expected.json" > /dev/null
chmod 600 "$private/timer-expected.json"
timer_session_id=$(python3 - "$private/account.json" "$private/timer-expected.json" "$evidence/frozen-offline-intent.json" <<'PYTIMERID'
import json,re,sys,uuid
fixture,added,original=[json.load(open(x)) for x in sys.argv[1:]]
assert re.fullmatch(r'gym-android-pilot-[a-f0-9]{32}@example\.invalid',fixture['email'])
value=added['captureId'];uuid.UUID(value)
assert value!=fixture['capture'] and added['originalHash']==original['fieldsHash'] and re.fullmatch('[a-f0-9]{64}',added['fieldsHash'])
print(value)
PYTIMERID
)
node android/live-qa/web-peer.mjs "$private/account.json" read "$timer_session_id" > "$evidence/web-timer-read.json"
python3 - "$private/timer-expected.json" "$evidence/web-timer-read.json" <<'PYTIMERHASH'
import json,sys
expected,actual=[json.load(open(x)) for x in sys.argv[1:]]
assert expected['fieldsHash']==actual['fieldsHash'],'Independent web timer capture differs from frozen native intent'
PYTIMERHASH
# Same logical phase, third invocation, provably new process for persistence.
# Home and normal am kill only (never force-stop or fabricate a lifecycle).
adb shell input keyevent KEYCODE_HOME
python3 - "$evidence/timer-process-restart.json" <<'PYTIMERPROCESS'
import json,subprocess,sys,time
end=time.monotonic()+45
attempts=0
while time.monotonic()<end:
    subprocess.run(['adb','shell','am','kill','es.codeoverdose.gym'],check=True,capture_output=True)
    attempts+=1
    time.sleep(.3)
    if not subprocess.run(['adb','shell','pidof','es.codeoverdose.gym'],capture_output=True,text=True).stdout.strip():
        json.dump({'normalKillObservedProcessAbsent':True,'normalKillAttempts':attempts},open(sys.argv[1],'w'));break
    time.sleep(.7)
else:raise SystemExit('Could not observe normal process death before timer default check')
PYTIMERPROCESS
run_phase verifyTimerSessionCleanup
node android/live-qa/web-peer.mjs "$private/account.json" absent "$timer_session_id" > "$evidence/web-timer-absent.json"
python3 - "$evidence" <<'PYTIMERCLEANUP'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1]);a=json.loads((root/'native-live-qa-timer-cleanup.json').read_text())
assert a['stage']=='verified'
for key in ['newProcessDefaultVisible','onlyAddedSessionDeleted','originalHashAndRoutineUnchanged','queueEmpty','defaultRestored']:
    assert a[key] is True,key
assert json.loads((root/'web-timer-absent.json').read_text())=={'absent':True}
PYTIMERCLEANUP
session_id=$(python3 - "$private/account.json" <<'PY'
import json,sys,uuid
value=json.load(open(sys.argv[1]))['capture'];uuid.UUID(value);print(value)
PY
)
node android/live-qa/web-peer.mjs "$private/account.json" read "$session_id" > "$evidence/web-read.json"
python3 - "$evidence/frozen-offline-intent.json" "$evidence/web-read.json" <<'PY'
import json,sys
expected=json.load(open(sys.argv[1]));actual=json.load(open(sys.argv[2]))
assert actual['fieldsHash']==expected['fieldsHash'],'Web readback differs from the complete frozen offline intent'
PY
node android/live-qa/web-peer.mjs "$private/account.json" edit "$session_id" 'Web APK QA' > "$evidence/web-edit.json"
run_phase verifyWebEditAndCleanup
adb root
adb wait-for-device
adb pull /data/user/0/es.codeoverdose.gym/files/native-live-qa-result.json "$evidence/installed-result.json"
adb shell dumpsys battery reset
[ "$normal_probe_exit" -eq 0 ] || { echo 'Additional normal-display real-clock diagnostic failed; compact results are separate.' >&2; exit 1; }
python3 - "$evidence" <<'PYPOSITIVEANCHOR'
import json,pathlib,sys
root=pathlib.Path(sys.argv[1])
shifts=[json.loads((root/f'native-live-qa-timer-{x}.json').read_text())['anchorAfterStart']['minimalCorrectionPx'] for x in ('multi','normal-probe')]
assert max(shifts)>0,'No real positive row correction was observed in this run'
PYPOSITIVEANCHOR
printf '%s\n' 'Installed release APK, 0.1 upgrade, offline cold/repeated alarms, normal and compact real countdowns, multi-set and web round trip passed (compact list moved by accessibility pages; finger drags are proven by the separate compact gate).'
