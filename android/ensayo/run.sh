#!/usr/bin/env bash
set -euo pipefail
[[ ${FIRESTORE_EMULATOR_HOST:-} == 127.0.0.1:8189 && ${FIREBASE_AUTH_EMULATOR_HOST:-} == 127.0.0.1:9099 && ${GCLOUD_PROJECT:-} == demo-gym-sync ]]
node tests/firestore/timer-local-seed.mjs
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
if [ "$status" -ne 0 ]; then
    for file in "$GYM_DEVICE_QA_EVIDENCE"/*.json; do [ -f "$file" ] && { echo "== ${file##*/}"; cut -c1-6000 "$file" | head -80; echo; }; done
fi
exit "$status"
