#!/usr/bin/env python3
"""Fail-closed installed QA receipt when no readable fixture exists.
Never export raw instrumentation text, exception messages or fixture data."""
import json
import re
import sys
from pathlib import Path

PHASES = frozenset({
    "prepareLocalTimerFixture", "guardLocalTransport", "verifyLocalOfflineTransport", "prepareBaseline", "verifyCompactChrome", "verifyCompactHomeEntry",
    "verifyUpgradeAndSync", "verifyTimerMultiSet", "verifyTimerRealClock", "verifyTimerNormalProbe", "verifyTimerSessionCleanup",
    "verifyNormalEnglishCrono", "verifyWebEditAndCleanup", "verifyTimerDefaultFocused", "verifyTimerDefaultFocusedPersistence", "startLocalDozeAlarm", "verifyLocalDozeDelivery", "discardLocalDozeFixture",
})
ERRORS = (
    "java.lang.AssertionError", "java.lang.VerifyError",
    "java.lang.NoClassDefFoundError", "java.lang.ClassNotFoundException",
    "java.lang.NoSuchMethodError", "java.lang.NoSuchFieldError",
    "java.lang.IncompatibleClassChangeError", "java.lang.ExceptionInInitializerError",
    "java.lang.IllegalStateException", "java.lang.IllegalArgumentException",
    "java.lang.NullPointerException", "java.lang.RuntimeException",
    "java.lang.SecurityException", "java.io.IOException", "java.io.FileNotFoundException",
    "android.util.AndroidRuntimeException", "android.content.ActivityNotFoundException",
)
LINK_ERRORS = frozenset(ERRORS[1:8])
SYMBOLS = (
    "es.codeoverdose.gym.LocalTimerFixtureTest", "es.codeoverdose.gym.LocalTimerApplication",
    "es.codeoverdose.gym.NativeBaselineJourneyTest",
    "es.codeoverdose.gym.NativeLiveJourneyTest",
    "es.codeoverdose.gym.NativeRealTimerJourneyTest",
    "es.codeoverdose.gym.MainActivity", "es.codeoverdose.gym.GymApplication",
    "es.codeoverdose.gym.GymViewModel", "es.codeoverdose.gym.GymState",
    "es.codeoverdose.gym.timer.RestReading", "es.codeoverdose.gym.timer.RestAction", "es.codeoverdose.gym.timer.RestTarget",
    "es.codeoverdose.gym.data.AuthStore", "es.codeoverdose.gym.data.GymDatabase",
    "es.codeoverdose.gym.timer.RestTimer", "androidx.test.runner.AndroidJUnitRunner",
)
METHODS = frozenset({
    "prepareLocalTimerFixture", "guardLocalTransport", "verifyLocalOfflineTransport", "prepareBaseline", "consentAndLanguage", "consent", "verifyTimerRealClock", "verifyTimerNormalProbe", "verifyRealClock", "installedVersionCode", "getApp",
    "verifyTimerDefaultFocused", "verifyTimerDefaultFocusedPersistence", "startLocalDozeAlarm", "verifyLocalDozeDelivery", "discardLocalDozeFixture", "getFixtureFile", "model", "language", "onCreate", "onStart", "onResume",
    "invoke", "invokeSuspend", "<init>", "<clinit>", "run",
})
MARKERS = {
    "instrumentationFailed": "INSTRUMENTATION_FAILED",
    "failuresBanner": "FAILURES!!!",
    "shortMessagePresent": "INSTRUMENTATION_RESULT: shortMsg=",
    "longMessagePresent": "INSTRUMENTATION_RESULT: longMsg=",
    "noTestsFound": "No tests found",
    "missingInstrumentation": "Unable to find instrumentation info",
    "processCrash": "Process crashed",
    "permissionDenial": "Permission Denial",
}
STATUS = re.compile(r"^INSTRUMENTATION_(STATUS_CODE|CODE):\s*(-?\d{1,4})\s*$")
COUNTS = re.compile(r"^Tests run:\s*(\d{1,4}),\s*Failures:\s*(\d{1,4})(?:,\s*Errors:\s*(\d{1,4}))?\s*$")
FRAME = re.compile(r"^at ([A-Za-z_$][A-Za-z0-9_.$]*)\.([A-Za-z0-9_$<>]+)\(([A-Za-z0-9_]+)\.(?:kt|java):(\d{1,6})\)$")
LIMIT = 1024 * 1024


def receipt(raw: str, phase: str, instrument: int, adb_root: int, adb_wait: int,
            fixture_check: int, pull: int, parse: int, raw_bytes: int, truncated: bool,
            raw_available: bool = True) -> dict:
    if phase not in PHASES or not (0 <= instrument <= 255 and 0 <= adb_root <= 255 and
            -1 <= adb_wait <= 255 and -1 <= fixture_check <= 255 and -1 <= pull <= 255 and -1 <= parse <= 255):
        raise ValueError("Invalid diagnostic context")
    types, linkage, frames, status_codes, result_codes, counts = set(), set(), [], [], [], []
    for line in raw.splitlines():
        stripped = line.strip()
        for prefix in ("INSTRUMENTATION_STATUS: stack=", "INSTRUMENTATION_RESULT: shortMsg=",
                       "INSTRUMENTATION_RESULT: longMsg=", "Caused by: "):
            if stripped.startswith(prefix):
                stripped = stripped[len(prefix):].strip()
        status = STATUS.fullmatch(stripped)
        if status:
            target = status_codes if status.group(1) == "STATUS_CODE" else result_codes
            if len(target) < 32:
                target.append(int(status.group(2)))
        count = COUNTS.fullmatch(stripped)
        if count and len(counts) < 8:
            counts.append({"tests": int(count.group(1)), "failures": int(count.group(2)),
                           "errors": int(count.group(3)) if count.group(3) else None})
        error = next((known for known in ERRORS if stripped == known or stripped.startswith(known + ":")), None)
        if error:
            types.add(error)
            if error in LINK_ERRORS:
                for known in SYMBOLS:
                    for pattern in (known, known.replace(".", "/")):
                        if re.search(r"(?<![A-Za-z0-9_.$/])(?:L)?" + re.escape(pattern) + r"(?![A-Za-z0-9_.$/])", stripped):
                            linkage.add(known)
        match = FRAME.fullmatch(stripped)
        if match and len(frames) < 32:
            owner, method, source, number = match.groups()
            known = next((symbol for symbol in SYMBOLS if owner == symbol or owner.startswith(symbol + "$")), None)
            if known and source == known.rsplit(".", 1)[-1]:
                frames.append({"class": known, "method": method if method in METHODS else "other",
                               "line": int(number)})
    return {
        "stage": "fixture-unavailable", "phase": phase,
        "instrumentExit": instrument, "adbRootExit": adb_root, "adbWaitExit": adb_wait,
        "fixtureCheckExit": fixture_check, "fixturePullExit": pull, "fixtureParseExit": parse,
        "rawBytes": raw_bytes, "rawTruncated": truncated, "rawAvailable": raw_available,
        "statusCodes": status_codes, "resultCodes": result_codes, "testCounts": counts,
        "markers": {name: marker in raw for name, marker in MARKERS.items()},
        "exceptionTypes": sorted(types), "knownLinkageSymbols": sorted(linkage),
        "knownFrames": frames,
    }


def self_test() -> None:
    secret = "DO_NOT_EXPORT_PRIVATE_123456"
    raw = f"""INSTRUMENTATION_STATUS: stack=java.lang.NoClassDefFoundError: Failed resolution of: Les/codeoverdose/gym/timer/RestReading;
    at es.codeoverdose.gym.NativeBaselineJourneyTest.prepareBaseline(NativeBaselineJourneyTest.kt:143)
    at es.codeoverdose.gym.NativeLiveJourneyTest.{secret}(NativeLiveJourneyTest.kt:160)
    at es.codeoverdose.gym.{secret}.run({secret}.kt:21)
Caused by: java.lang.ClassNotFoundException: {secret} person@example.invalid eyJxx.yyy.zzz
INSTRUMENTATION_STATUS_CODE: -2
INSTRUMENTATION_CODE: -1
INSTRUMENTATION_RESULT: shortMsg={secret}
Tests run: 1, Failures: 1, Errors: 0
INSTRUMENTATION_FAILED: {secret}
FAILURES!!!
"""
    result = receipt(raw, "prepareBaseline", 1, 0, 0, 1, -1, -1, len(raw.encode()), False)
    encoded = json.dumps(result)
    assert secret not in encoded and "person@example.invalid" not in encoded and "eyJxx" not in encoded
    assert result["exceptionTypes"] == ["java.lang.ClassNotFoundException", "java.lang.NoClassDefFoundError"]
    assert result["knownLinkageSymbols"] == ["es.codeoverdose.gym.timer.RestReading"]
    assert result["statusCodes"] == [-2] and result["resultCodes"] == [-1]
    assert result["testCounts"] == [{"tests": 1, "failures": 1, "errors": 0}]
    assert result["knownFrames"] == [
        {"class": "es.codeoverdose.gym.NativeBaselineJourneyTest", "method": "prepareBaseline", "line": 143},
        {"class": "es.codeoverdose.gym.NativeLiveJourneyTest", "method": "other", "line": 160},
    ]
    assert result["markers"]["instrumentationFailed"] and result["markers"]["shortMessagePresent"]
    assert not result["markers"]["longMessagePresent"]
    hostile = "\n".join(f"INSTRUMENTATION_STATUS: stack={secret}{n}" for n in range(100))
    out = receipt(hostile, "verifyTimerMultiSet", 0, 0, 0, 1, -1, -1, len(hostile), False)
    assert not out["exceptionTypes"] and not out["knownFrames"] and secret not in json.dumps(out)
    print("Pre-fixture diagnostic allowlist self-test passed")


def main() -> None:
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        return
    if len(sys.argv) != 10:
        raise SystemExit("Invalid diagnostic arguments")
    raw_path, destination, phase, instrument, adb_root, adb_wait, fixture_check, pull, parse = sys.argv[1:]
    try:
        size = Path(raw_path).stat().st_size
        with open(raw_path, "rb") as handle:
            data = handle.read(LIMIT)
            if size > LIMIT:
                handle.seek(max(LIMIT, size - LIMIT))
                data += b"\n" + handle.read(LIMIT)
        available = True
    except OSError:
        data, size, available = b"", 0, False
    try:
        output = receipt(data.decode("utf-8", "replace"), phase, int(instrument), int(adb_root), int(adb_wait),
                         int(fixture_check), int(pull), int(parse), size, size > 2 * LIMIT, available)
        Path(destination).write_text(json.dumps(output, sort_keys=True, indent=2) + "\n", encoding="utf-8")
    except (OSError, ValueError):
        raise SystemExit("Could not write allowlisted pre-fixture diagnostic")


if __name__ == "__main__":
    main()
