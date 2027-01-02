#!/usr/bin/env bash
set -euo pipefail
[[ ${FIRESTORE_EMULATOR_HOST:-} == 127.0.0.1:8189 && ${FIREBASE_AUTH_EMULATOR_HOST:-} == 127.0.0.1:9099 && ${GCLOUD_PROJECT:-} == demo-gym-sync ]]
node tests/firestore/timer-local-seed.mjs
for attempt in 1 2 3 4 5; do
    adb wait-for-device; adb root > /dev/null 2>&1 && break
    sleep 3
done
sleep 2; adb wait-for-device
adb push android/ensayo/airgap.sh /data/local/tmp/gym-airgap.sh > /dev/null
adb shell 'nohup sh /data/local/tmp/gym-airgap.sh > /data/local/tmp/gym-airgap.log 2>&1 &'
sleep 1; adb shell pgrep -f gym-airgap.sh > /dev/null && echo '== FACT airplane mode really cuts the local server'
node android/ensayo/far-server.mjs &
far=$!; trap 'kill $far 2> /dev/null || true' EXIT; sleep 1; kill -0 $far
status=0
NODE_USE_ENV_PROXY=0 NO_PROXY=127.0.0.1 NODE_OPTIONS="--import=file://$PWD/android/ensayo/local-fetch.mjs" \
    ./android/live-qa/run-device-journey.sh || status=$?
# Every account and workout here is synthetic and dies with this runner, so
# the already redacted reports can be read in the job log.
echo "== REHEARSAL EXIT $status"
for file in "$GYM_DEVICE_QA_EVIDENCE"/*.txt; do
    [ -f "$file" ] || continue
    if grep -q 'OK (1 test)' "$file"; then echo "== PASS ${file##*/}"; else echo "== FAIL ${file##*/}"; cut -c1-600 "$file" | head -160; fi
done
python3 - "$GYM_DEVICE_QA_EVIDENCE" <<'PYFACTS' || true
import json,pathlib,sys
root=pathlib.Path(sys.argv[1])
for name in ('multi','normal-probe'):
    a=json.loads((root/f'native-live-qa-timer-{name}.json').read_text());anchor=a.get('anchorAfterStart',{'minimalCorrectionPx':None,'observedCorrectionPx':None,'elapsedMs':None})
    print('== FACT',name,'correction',anchor['minimalCorrectionPx'],'observed',anchor['observedCorrectionPx'],'elapsed',anchor['elapsedMs'],'pages',a.get('localAccessibilityActionCount'))
    print('== FACT',name,'stage',a.get('stage'),'failedAt',a.get('failedAt'),'list',anchor.get('beforeList'),'cancel',a.get('cancelRead'),'clean',a.get('cleanupVerified'))
    print('== FACT',name,'third start from alert ms',a.get('thirdStartFromSecondAlertMs'),'alert waits',a.get('installedAlertWaitsMs'),'failedAt',a.get('failedAt'))
    print('== FACT',name,'options touch',json.dumps(a.get('optionsTouch')),'turns',a.get('wornTurns'),'failure',a.get('wornFailure'))
    ticks=[x['highElapsedMs'] for x in a.get('sampledSeconds',[])]
    print('== FACT',name,'rests',a.get('savedMeasuredRests'),'largest sample gap ms',max([b-c for c,b in zip(ticks,ticks[1:])],default=None))
PYFACTS
adb shell cat /data/local/tmp/gym-airgap.log 2> /dev/null | head -5 || true
# What really reached the local server, by collection. A routine here after a
# red baseline means the 10.0.2.2 shortcut leaked through airplane mode, which
# a real host name cannot do.
curl -s -H 'Authorization: Bearer owner' -H 'Content-Type: application/json' -X POST \
    'http://127.0.0.1:8189/v1/projects/demo-gym-sync/databases/(default)/documents:runQuery' \
    -d '{"structuredQuery":{"from":[{"allDescendants":true}]}}' | python3 -c 'import collections,json,sys
rows=json.load(sys.stdin);names=[r["document"]["name"].split("/")[-2] for r in rows if "document" in r]
print("== FACT server documents",dict(collections.Counter(names)))' || true
if [ "$status" -ne 0 ]; then
    for file in "$GYM_DEVICE_QA_EVIDENCE"/*.json; do [ -f "$file" ] && { echo "== ${file##*/}"; fold -w 12000 "$file" | head -80; echo; }; done
fi
exit "$status"
