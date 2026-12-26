#!/usr/bin/env bash
set -euo pipefail
if [[ $# -ne 4 ]]; then
    echo 'Usage: sign-personal.sh KEYSTORE PASSWORD_FILE UNSIGNED_APK OUTPUT_APK' >&2
    exit 2
fi
sdk="${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}"
build_tools="$sdk/build-tools/35.0.0"
keystore="$1"
password_file="$2"
unsigned_apk="$3"
output_apk="$4"
[[ -f "$keystore" && -f "$password_file" && -f "$unsigned_apk" ]]
[[ ! -e "$output_apk" ]] || { echo 'Output already exists; choose a new artifact name.' >&2; exit 2; }
aligned_apk="$(mktemp "${TMPDIR:-/tmp}/gym-aligned.XXXXXX.apk")"
trap 'rm -f "$aligned_apk"' EXIT
"$build_tools/zipalign" -f -p 4 "$unsigned_apk" "$aligned_apk"
"$build_tools/apksigner" sign --ks "$keystore" --ks-key-alias gym-personal \
    --ks-pass "file:$password_file" --key-pass "file:$password_file" \
    --out "$output_apk" "$aligned_apk"
"$build_tools/apksigner" verify --verbose --print-certs "$output_apk"
"$build_tools/zipalign" -c -p 4 "$output_apk"
