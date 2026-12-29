#!/usr/bin/env bash
# Compile the exact local instrumentation keyboard predicates; never device input.
set -euo pipefail
umask 077
root=$(cd "$(dirname "$0")/../.." && pwd)
classes=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/gym-keyboard-admission.XXXXXX")
trap 'rm -rf "$classes"' EXIT
javac --release 17 -d "$classes" \
    "$root/android/app/src/androidTest/java/es/codeoverdose/gym/LocalKeyboardAdmission.java" \
    "$root/android/live-qa/LocalKeyboardAdmissionSelfTest.java"
java -cp "$classes" es.codeoverdose.gym.LocalKeyboardAdmissionSelfTest
