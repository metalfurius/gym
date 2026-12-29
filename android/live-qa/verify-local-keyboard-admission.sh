#!/usr/bin/env bash
# Compile the exact local instrumentation keyboard predicates; never device input.
set -euo pipefail
umask 077
root=$(cd "$(dirname "$0")/../.." && pwd)
classes=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/gym-keyboard-admission.XXXXXX")
trap 'rm -rf "$classes"' EXIT
javac --release 17 -d "$classes" \
    "$root/android/app/src/androidTest/java/es/codeoverdose/gym/LocalKeyboardAdmission.java" \
    "$root/android/live-qa/LocalKeyboardAdmissionSelfTest.java" \
    "$root/android/app/src/androidTest/java/es/codeoverdose/gym/LocalFocusDismissalAdmission.java" \
    "$root/android/live-qa/LocalFocusDismissalAdmissionSelfTest.java"
java -cp "$classes" es.codeoverdose.gym.LocalKeyboardAdmissionSelfTest
java -cp "$classes" es.codeoverdose.gym.LocalFocusDismissalAdmissionSelfTest
python3 "$root/android/live-qa/check-focus-dismissal-source.py"
python3 "$root/android/live-qa/check-integrated-default-input.py"
