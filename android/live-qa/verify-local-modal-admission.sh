#!/usr/bin/env bash
# Compile the exact instrumentation guard with deterministic negative cases.
set -euo pipefail
umask 077
root=$(cd "$(dirname "$0")/../.." && pwd)
classes=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/gym-modal-admission.XXXXXX")
trap 'rm -rf "$classes"' EXIT
javac --release 17 -d "$classes" \
    "$root/android/app/src/androidTest/java/es/codeoverdose/gym/LocalModalAdmission.java" \
    "$root/android/live-qa/LocalModalAdmissionSelfTest.java"
java -cp "$classes" es.codeoverdose.gym.LocalModalAdmissionSelfTest
