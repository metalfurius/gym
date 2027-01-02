#!/usr/bin/env bash
# Exact instrumentation guard; deterministic geometry and source checks only.
set -euo pipefail
umask 077
root=$(cd "$(dirname "$0")/../.." && pwd)
classes=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/gym-physical-gap.XXXXXX")
trap 'rm -rf "$classes"' EXIT
javac --release 17 -d "$classes" \
    "$root/android/app/src/androidTest/java/es/codeoverdose/gym/PhysicalGapAdmission.java" \
    "$root/android/live-qa/PhysicalGapAdmissionSelfTest.java"
java -cp "$classes" es.codeoverdose.gym.PhysicalGapAdmissionSelfTest
python3 "$root/android/live-qa/check-physical-gap-diagnostic.py" --self-test
