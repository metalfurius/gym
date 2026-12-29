#!/usr/bin/env bash
# Compile exactly the instrumentation helper, without Android or dependencies.
set -euo pipefail
umask 077
root=$(cd "$(dirname "$0")/../.." && pwd)
classes=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/gym-offline-readiness.XXXXXX")
trap 'rm -rf "$classes"' EXIT
javac --release 17 -d "$classes" \
    "$root/android/app/src/androidTestTimerLocalQa/java/es/codeoverdose/gym/LocalOfflineReadiness.java" \
    "$root/android/live-qa/LocalOfflineReadinessSelfTest.java"
java -cp "$classes" es.codeoverdose.gym.LocalOfflineReadinessSelfTest
