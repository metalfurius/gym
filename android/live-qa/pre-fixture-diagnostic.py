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
    "verifyNormalEnglishCrono", "verifyWebEditAndCleanup", "verifyTimerDefaultFocused", "verifyTimerDefaultFocusedPersistence", "startLocalDozeAlarm", "verifyLocalDozeDelivery", "discardLocalDozeFixture", "cancelLocalDozeStartProbe",
    "verifyMissingAlertNotice", "verifyCompactShadow", "verifyCompactShadowCleanup",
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
    "es.codeoverdose.gym.NativeNormalShadowJourneyTest",
    "es.codeoverdose.gym.NativeCompactShadowJourneyTest",
    "es.codeoverdose.gym.MainActivity", "es.codeoverdose.gym.GymApplication",
    "es.codeoverdose.gym.GymViewModel", "es.codeoverdose.gym.GymState",
    "es.codeoverdose.gym.timer.RestReading", "es.codeoverdose.gym.timer.RestAction", "es.codeoverdose.gym.timer.RestTarget",
    "es.codeoverdose.gym.data.AuthStore", "es.codeoverdose.gym.data.GymDatabase",
    "es.codeoverdose.gym.timer.RestTimer", "androidx.test.runner.AndroidJUnitRunner",
)
METHODS = frozenset({
    "prepareLocalTimerFixture", "guardLocalTransport", "verifyLocalOfflineTransport", "prepareBaseline", "consentAndLanguage", "consent", "verifyTimerRealClock", "verifyTimerNormalProbe", "verifyRealClock", "installedVersionCode", "getApp",
    "verifyTimerDefaultFocused", "verifyTimerDefaultFocusedPersistence", "startLocalDozeAlarm", "verifyLocalDozeDelivery", "discardLocalDozeFixture", "cancelLocalDozeStartProbe", "getFixtureFile", "model", "language", "onCreate", "onStart", "onResume",
    "invoke", "invokeSuspend", "<init>", "<clinit>", "run",
    "verifyMissingAlertNotice", "verifyCompactShadow", "verifyCompactShadowCleanup", "reach", "waitReal", "offline", "bind", "drag", "touch", "back",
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


# Exact long-start-only diagnostic contract. Source names from official Maven
# runner1.6.2/core1.6.1/junit1.2.1/monitor1.7.2/Compose1.8.0 source jars.
# Do not broaden the older non-Doze fixture diagnostic.
DOZE_START_STAGES = (
    "CONSTRUCTOR_ENTER", "COMPOSE_RULE_CREATED", "RULE_ENTER", "BEFORE_ENTER",
    "BEFORE_VENUE_CHECKED", "BEFORE_LANGUAGE_DONE", "BODY_ENTER", "VENUE_CHECKED",
    "PID_CHECKED", "DISPLAY_CHECKED", "DURATION_PERMISSIONS_CHECKED", "OWNER_CHECKED",
    "BASELINE_CHECKED", "PRIVATE_ABSENCE_CHECKED", "DEFAULT_SEEDED", "DEFAULT_OBSERVED",
    "OFFLINE_OBSERVED", "OVERLAY_CLEAR", "ROUTINES_OPEN", "WORKOUT_STARTED",
    "DRAFT_BOUND", "WORKOUT_READY", "NOTIFICATION_ABSENCE", "START_TOUCHED",
    "TIMER_PERSISTENCE", "COUNTER_VISIBLE", "PENDING_INTENT_FOUND", "ALARM_CLOCK_BOUND",
    "OFFLINE_PERSISTENCE_CHECKED", "PRIVATE_FIXTURE_WRITTEN", "REGISTRATION_DUMP_WRITTEN", "HOME_PRESSED",
    "BODY_COMPLETE",
)
DIRECT_DOZE_START_STAGES = (
    "CONSTRUCTOR_ENTER", "DIRECT_BINDER_CREATED", "RULE_ENTER", "BEFORE_ENTER",
    "BEFORE_VENUE_CHECKED", "BEFORE_ACTIVITY_BOUND", "BEFORE_LANGUAGE_DONE", "BODY_ENTER",
    "VENUE_CHECKED", "PID_CHECKED", "DISPLAY_CHECKED", "DURATION_PERMISSIONS_CHECKED",
    "OWNER_CHECKED", "BASELINE_CHECKED", "PRIVATE_ABSENCE_CHECKED", "DEFAULT_SEEDED",
    "DEFAULT_OBSERVED", "OFFLINE_OBSERVED", "OVERLAY_CLEAR", "ROUTINES_OPEN",
    "WORKOUT_STARTED", "DRAFT_BOUND", "WORKOUT_READY", "NOTIFICATION_ABSENCE",
    "START_TOUCHED", "TIMER_PERSISTENCE", "COUNTER_VISIBLE", "PENDING_INTENT_FOUND",
    "ALARM_CLOCK_BOUND", "OFFLINE_PERSISTENCE_CHECKED", "PRIVATE_FIXTURE_WRITTEN", "REGISTRATION_DUMP_WRITTEN",
    "HOME_PRESSED", "BODY_COMPLETE",
)
DOZE_STAGE_PREFIX = "GYM_LONG_DOZE_STAGE="
DOZE_MARKER = re.compile(r"^GYM_LONG_DOZE_STAGE=([A-Z_]{1,48})$")
DOZE_FRAME = re.compile(r"^at ([A-Za-z_$][A-Za-z0-9_.$]*)\.([A-Za-z0-9_$<>-]+)\(([A-Za-z0-9_]+(?:\.android)?\.(?:kt|java)):(\d{1,6})\)$")
DOZE_FRAME_SOURCES = {
    "es.codeoverdose.gym.LongLocalDozeJourneyTest": "LongLocalDozeJourneyTest.kt",
    "es.codeoverdose.gym.LocalDozeHomeProof": "LocalDozeHomeProof.java",
    "androidx.compose.ui.test.junit4.AndroidComposeTestRule": "AndroidComposeTestRule.android.kt",
    "androidx.compose.ui.test.AndroidComposeUiTestEnvironment": "ComposeUiTest.android.kt",
    "androidx.compose.ui.test.ComposeRootRegistry": "ComposeRootRegistry.android.kt",
    "androidx.test.core.app.ActivityScenario": "ActivityScenario.java",
    "androidx.test.core.app.InstrumentationActivityInvoker": "InstrumentationActivityInvoker.java",
    "androidx.test.ext.junit.rules.ActivityScenarioRule": "ActivityScenarioRule.java",
    "androidx.test.runner.MonitoringInstrumentation": "MonitoringInstrumentation.java",
    "androidx.test.internal.runner.TestExecutor": "TestExecutor.java",
}
DOZE_FRAME_METHODS = frozenset({
    "<init>", "<clinit>", "apply", "evaluate", "runTest", "getActivity", "getScenario",
    "before", "after", "launch", "launchInternal", "startActivity", "startActivitySync",
    "waitForActivityToBecomeAnyOf", "waitForIdleSync", "onStart", "finish", "execute",
    "getInstrumentation", "registerComposeRoot", "run", "invoke", "invokeSuspend",
    "startLocalDozeAlarm", "consentAndLanguage", "ownedBinding", "boundActivity",
    "runMain", "onMain", "tree", "sample", "ownedContext", "longTap", "safeLane",
    "chooseLane", "resolve", "ready", "listNode", "pinnedVisible", "waitReal",
    "ownWindow", "enableInteractiveWindows", "restoreInteractiveWindows", "reportWindowFact", "launcherBackground",
    "homeRead", "resolveHome", "appBackgroundState", "resolve", "foreground", "selfTest", "must", "record", "component",
})

# Source-fixed direct long-start service flag and same-snapshot window facts.
# No raw IDs, package names, dimensions, flag integers, text or exception
# messages. A missing side channel never proves a failure or a success.
WINDOW_PREFIX = "GYM_LONG_DOZE_WINDOW="
WINDOW_FLAGS = frozenset({
    "FLAG_INITIAL_ON","FLAG_INITIAL_OFF","FLAG_VERIFIED_EXACT","FLAG_VERIFIED_MISMATCH",
    "FLAG_AT_WINDOW_ON","FLAG_AT_WINDOW_OFF","FLAG_RESTORED_EXACT","FLAG_RESTORED_MISMATCH",
})
WINDOW_ROW = re.compile(r"^WINDOW\|(ZERO|ONE|MULTIPLE)\|(APPLICATION|OTHER|NA)\|(YES|NO|NA)\|(YES|NO|NA)\|(ZERO|ONE|MULTIPLE)\|(YES|NO|NA)$")
HOME_DURATIONS=("LE100","LE500","LE1000","LE2500","LE5000","GT5000")
HOME_OS_RESOLUTION=frozenset({"HOME_OS_RESOLVE_OK","HOME_OS_RESOLVE_INVALID"})
HOME_OS_ROW=re.compile(r"^HOME_OS\|(NATIVE_NOT_READY|READ_FAILED|ATM_UNSUPPORTED|ATM_NOT_HOME|WMS_UNSUPPORTED|WMS_NOT_HOME|FOCUS_BLOCK_UNSUPPORTED|OWNER_MISMATCH|ACTIVITY_MISMATCH|PROVED)\|(YES|NO)\|(YES|NO)\|(YES|NO)\|(YES|NO|NA)\|(YES|NO|NA)\|(YES|NO|NA)\|(LE100|LE500|LE1000|LE2500|LE5000|GT5000)$")
HOME_ROW = re.compile(r"^HOME\|(ABSENT|OTHER_PACKAGE|LAUNCHER_INVISIBLE|LAUNCHER_VISIBLE)\|(YES|NO|NA)\|(YES|NO|NA)\|(YES|NO|NA)\|(LE100|LE500|LE1000|LE2500|LE5000|GT5000)\|(LE100|LE500|LE1000|LE2500|LE5000|GT5000)$")


def direct_window_diagnostic(raw: str, truncated: bool, available: bool) -> dict:
    def result(state,flags=(),windows=(),home=(),resolution=None,os_home=()):
        row={"state":state,"flags":list(flags),"windows":list(windows)}
        if home:
            row["home"]=list(home)
        if resolution is not None:
            row["osHomeResolution"]=resolution
        if os_home:
            row["osHome"]=list(os_home)
        return row
    if not available or truncated:
        return result("unavailable")
    facts,flags,windows,home,os_home=[],[],[],[],[]
    resolution=None
    overflow=False
    for line in raw.splitlines():
        if WINDOW_PREFIX not in line:
            continue
        if not line.startswith(WINDOW_PREFIX):
            return result("invalid")
        fact=line[len(WINDOW_PREFIX):]
        if overflow:
            return result("invalid")
        if fact=="OVERFLOW":
            if len(facts)!=16:
                return result("invalid")
            overflow=True
            continue
        if len(facts)>=16 or fact in facts:
            return result("invalid")
        if fact in WINDOW_FLAGS:
            for pair in (("FLAG_INITIAL_ON","FLAG_INITIAL_OFF"),("FLAG_VERIFIED_EXACT","FLAG_VERIFIED_MISMATCH"),
                         ("FLAG_RESTORED_EXACT","FLAG_RESTORED_MISMATCH")):
                if fact in pair and any(v in pair for v in flags):
                    return result("invalid")
            flags.append(fact)
        elif fact in HOME_OS_RESOLUTION:
            if resolution is not None:
                return result("invalid")
            resolution=fact
        elif fact.startswith("HOME_OS|"):
            row=HOME_OS_ROW.fullmatch(fact)
            if row is None or resolution!="HOME_OS_RESOLVE_OK":
                return result("invalid")
            os_result,decor,no_focus,background,end_decor,end_focus,end_background,total=row.groups()
            initial=(decor,no_focus,background)
            final=(end_decor,end_focus,end_background)
            if ((os_result=="NATIVE_NOT_READY")!=(initial!=("YES","YES","YES")) or
                (os_result=="PROVED" and "NA" in final) or
                (os_result!="PROVED" and final!=("NA","NA","NA"))):
                return result("invalid")
            os_home.append({"osResult":os_result,"sameDecor":decor,"noFocus":no_focus,"nonResumed":background,
                            "finalSameDecor":end_decor,"finalNoFocus":end_focus,"finalNonResumed":end_background,
                            "totalRead":total})
        elif fact.startswith("HOME|"):
            row=HOME_ROW.fullmatch(fact)
            if row is None:
                return result("invalid")
            root,decor,no_focus,background,root_ms,total_ms=row.groups()
            if ((root=="LAUNCHER_VISIBLE" and "NA" in (decor,no_focus,background)) or
                (root!="LAUNCHER_VISIBLE" and (decor,no_focus,background)!=("NA","NA","NA")) or
                HOME_DURATIONS.index(root_ms)>HOME_DURATIONS.index(total_ms)):
                return result("invalid")
            home.append({"root":root,"sameDecor":decor,"noFocus":no_focus,"nonResumed":background,
                         "rootRead":root_ms,"totalRead":total_ms})
        else:
            row=WINDOW_ROW.fullmatch(fact)
            if row is None:
                return result("invalid")
            matches,kind,active,focused,qualified,contained=row.groups()
            if matches=="ONE":
                if "NA" in (kind,active,focused,contained):
                    return result("invalid")
                if kind=="APPLICATION" and "YES" in (active,focused) and qualified=="ZERO":
                    return result("invalid")
            elif (kind,active,focused,contained)!=("NA","NA","NA","NA"):
                return result("invalid")
            windows.append({"matches":matches,"type":kind,"active":active,"focused":focused,
                            "qualifiedApplicationWindows":qualified,"rootContained":contained})
        facts.append(fact)
    if overflow:
        return result("overflow")
    return result("observed",flags,windows,home,resolution,os_home) if facts else result("absent")


def doze_start_diagnostic(raw: str, truncated: bool, available: bool) -> dict:
    stages, frames = [], []
    invalid = False
    overflow = False
    for line in raw.splitlines():
        # AOSP -w pretty stream writes a standalone fixed marker, not a
        # generic substring or arbitrary message. Never export malformed text.
        if DOZE_STAGE_PREFIX in line:
            marker = DOZE_MARKER.fullmatch(line)
            if marker is None or len(stages)>=max(len(DOZE_START_STAGES),len(DIRECT_DOZE_START_STAGES))+3:
                invalid = True
            elif marker[1] not in DOZE_START_STAGES+DIRECT_DOZE_START_STAGES+("CLEANUP_ENTER","CLEANUP_COMPLETE","RULE_EXIT"):
                invalid = True
            else:
                stages.append(marker[1])
        frame = DOZE_FRAME.fullmatch(line.strip())
        if frame is None:
            continue
        owner, method, source, index = frame.groups()
        known = next((name for name, file in DOZE_FRAME_SOURCES.items()
                      if (owner==name or owner.startswith(name+"$")) and source==file), None)
        if known is None:
            continue
        row = {"class":known,"method":method if method in DOZE_FRAME_METHODS else "other","line":int(index)}
        if row not in frames:
            if len(frames)<32:frames.append(row)
            else:overflow=True
    # Marker emission is best-effort: only a complete chronological prefix
    # and explicitly possible failure-cleanup/final rule tail are interpretable.
    if not available or truncated:
        state = "unavailable"
    elif invalid:
        state = "invalid"
    elif not stages:
        state = "absent"
    else:
        split = next((i for i,v in enumerate(stages) if v in ("CLEANUP_ENTER","CLEANUP_COMPLETE","RULE_EXIT")),len(stages))
        prefix,tail = stages[:split],stages[split:]
        expected = DIRECT_DOZE_START_STAGES if len(prefix)>1 and prefix[1]=="DIRECT_BINDER_CREATED" else DOZE_START_STAGES
        valid = bool(prefix) and tuple(prefix)==expected[:len(prefix)]
        if tail and tail[-1]=="RULE_EXIT":
            valid = valid and "RULE_ENTER" in prefix
            tail = tail[:-1]
        if tail:
            valid = (valid and "PRIVATE_ABSENCE_CHECKED" in prefix and "BODY_COMPLETE" not in prefix
                     and tail in (["CLEANUP_ENTER"],["CLEANUP_ENTER","CLEANUP_COMPLETE"]))
        state = "observed-prefix" if valid else "invalid"
    result={"checkpointState":state,"checkpoints":stages if state=="observed-prefix" else [],
            "frameworkFrames":frames,"frameworkFramesTruncated":overflow}
    # Keep historical Compose/other-phase receipt shape frozen. Interpret
    # direct window facts only after the actual closed direct prefix.
    if state=="observed-prefix" and stages[:2]==list(DIRECT_DOZE_START_STAGES[:2]):
        result["directWindowDiagnostic"]=direct_window_diagnostic(raw,truncated,available)
    return result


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
    result = {
        "stage": "fixture-unavailable", "phase": phase,
        "instrumentExit": instrument, "adbRootExit": adb_root, "adbWaitExit": adb_wait,
        "fixtureCheckExit": fixture_check, "fixturePullExit": pull, "fixtureParseExit": parse,
        "rawBytes": raw_bytes, "rawTruncated": truncated, "rawAvailable": raw_available,
        "statusCodes": status_codes, "resultCodes": result_codes, "testCounts": counts,
        "markers": {name: marker in raw for name, marker in MARKERS.items()},
        "exceptionTypes": sorted(types), "knownLinkageSymbols": sorted(linkage),
        "knownFrames": frames,
    }
    if phase == "startLocalDozeAlarm":
        result["dozeStartDiagnostic"] = doze_start_diagnostic(raw,truncated,raw_available)
    return result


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
    # Long-only source-backed framework frames and fixed marker evidence.
    marker_rows=lambda stages:"\n".join(DOZE_STAGE_PREFIX+name for name in stages)
    early=marker_rows(DOZE_START_STAGES[:3]+("RULE_EXIT",))
    raw_long=early+f"""
java.lang.IllegalStateException: {secret} user@example.invalid
    at androidx.compose.ui.test.junit4.AndroidComposeTestRule$apply$1.evaluate(AndroidComposeTestRule.android.kt:291)
    at androidx.test.core.app.ActivityScenario.launchInternal(ActivityScenario.java:349)
    at androidx.test.core.app.ActivityScenario.{secret}(ActivityScenario.java:400)
    at androidx.test.core.app.ActivityScenario.launchInternal(Other.java:349)
    at androidx.test.core.app.{secret}.launchInternal({secret}.java:349)
    at androidx.compose.ui.test.AndroidComposeUiTestEnvironment.runTest(ComposeUiTest.android.kt:356)
    at androidx.test.runner.AndroidJUnitRunner.onStart(AndroidJUnitRunner.java:463)
"""
    long=receipt(raw_long,"startLocalDozeAlarm",0,0,0,-1,-1,-1,len(raw_long.encode()),False)
    d=long["dozeStartDiagnostic"]
    assert d["checkpointState"]=="observed-prefix" and d["checkpoints"]==list(DOZE_START_STAGES[:3]+("RULE_EXIT",))
    assert d["frameworkFrames"]==[
        {"class":"androidx.compose.ui.test.junit4.AndroidComposeTestRule","method":"evaluate","line":291},
        {"class":"androidx.test.core.app.ActivityScenario","method":"launchInternal","line":349},
        {"class":"androidx.test.core.app.ActivityScenario","method":"other","line":400},
        {"class":"androidx.compose.ui.test.AndroidComposeUiTestEnvironment","method":"runTest","line":356}]
    assert secret not in json.dumps(long) and "user@example.invalid" not in json.dumps(long)
    assert long["exceptionTypes"]==["java.lang.IllegalStateException"]
    normal=receipt(raw_long,"verifyTimerMultiSet",0,0,0,-1,-1,-1,len(raw_long.encode()),False)
    assert "dozeStartDiagnostic" not in normal
    prefix=DOZE_START_STAGES[:DOZE_START_STAGES.index("DEFAULT_SEEDED")+1]
    for sequence in (DOZE_START_STAGES,DOZE_START_STAGES+("RULE_EXIT",),prefix,
                     prefix+("CLEANUP_ENTER",),prefix+("CLEANUP_ENTER","CLEANUP_COMPLETE","RULE_EXIT")):
        actual=doze_start_diagnostic(marker_rows(sequence),False,True)
        assert actual["checkpointState"]=="observed-prefix" and actual["checkpoints"]==list(sequence)
    for sequence in (("RULE_ENTER",),DOZE_START_STAGES[:3]+("RULE_ENTER",),
                     DOZE_START_STAGES[:2]+("CLEANUP_ENTER",),prefix+("CLEANUP_COMPLETE",),
                     DOZE_START_STAGES[:2]+("RULE_EXIT",),DOZE_START_STAGES+("CLEANUP_ENTER",),
                     prefix+("RULE_EXIT","CLEANUP_ENTER"),prefix+(secret,)):
        actual=doze_start_diagnostic(marker_rows(sequence),False,True)
        assert actual["checkpointState"]=="invalid" and not actual["checkpoints"] and secret not in json.dumps(actual)
    assert doze_start_diagnostic("Nested "+early,False,True)["checkpointState"]=="invalid"
    direct=marker_rows(DIRECT_DOZE_START_STAGES+("RULE_EXIT",))+"\n    at es.codeoverdose.gym.LongLocalDozeJourneyTest.longTap(LongLocalDozeJourneyTest.kt:254)"
    direct_result=doze_start_diagnostic(direct,False,True)
    assert direct_result["checkpointState"]=="observed-prefix" and direct_result["checkpoints"]==list(DIRECT_DOZE_START_STAGES+("RULE_EXIT",))
    assert direct_result["frameworkFrames"]==[{"class":"es.codeoverdose.gym.LongLocalDozeJourneyTest","method":"longTap","line":254}]
    # Closed direct flag and window observations, including legitimate
    # absent window list and malformed/hostile negatives. Old routes frozen.
    win=lambda *facts:"\n".join(WINDOW_PREFIX+fact for fact in facts)
    facts=("FLAG_INITIAL_OFF","FLAG_VERIFIED_EXACT","FLAG_AT_WINDOW_ON",
           "WINDOW|ZERO|NA|NA|NA|ZERO|NA","WINDOW|ONE|APPLICATION|YES|YES|ONE|YES","FLAG_RESTORED_EXACT")
    observed=doze_start_diagnostic(direct+"\n"+win(*facts),False,True)["directWindowDiagnostic"]
    assert observed=={"state":"observed","flags":[facts[i] for i in (0,1,2,5)],"windows":[
        {"matches":"ZERO","type":"NA","active":"NA","focused":"NA","qualifiedApplicationWindows":"ZERO","rootContained":"NA"},
        {"matches":"ONE","type":"APPLICATION","active":"YES","focused":"YES","qualifiedApplicationWindows":"ONE","rootContained":"YES"}]}
    assert direct_result["directWindowDiagnostic"]=={"state":"absent","flags":[],"windows":[]}
    home_facts=("HOME|ABSENT|NA|NA|NA|LE100|LE100","HOME|OTHER_PACKAGE|NA|NA|NA|LE500|LE500",
                "HOME|LAUNCHER_INVISIBLE|NA|NA|NA|LE100|LE500",
                "HOME|LAUNCHER_VISIBLE|YES|NO|YES|LE100|LE500",
                "HOME|LAUNCHER_VISIBLE|YES|YES|YES|LE5000|GT5000")
    home=direct_window_diagnostic(win(*facts,*home_facts),False,True)
    assert home["state"]=="observed" and home["flags"]==observed["flags"] and home["windows"]==observed["windows"]
    assert home["home"]==[
        {"root":"ABSENT","sameDecor":"NA","noFocus":"NA","nonResumed":"NA","rootRead":"LE100","totalRead":"LE100"},
        {"root":"OTHER_PACKAGE","sameDecor":"NA","noFocus":"NA","nonResumed":"NA","rootRead":"LE500","totalRead":"LE500"},
        {"root":"LAUNCHER_INVISIBLE","sameDecor":"NA","noFocus":"NA","nonResumed":"NA","rootRead":"LE100","totalRead":"LE500"},
        {"root":"LAUNCHER_VISIBLE","sameDecor":"YES","noFocus":"NO","nonResumed":"YES","rootRead":"LE100","totalRead":"LE500"},
        {"root":"LAUNCHER_VISIBLE","sameDecor":"YES","noFocus":"YES","nonResumed":"YES","rootRead":"LE5000","totalRead":"GT5000"}]
    for malformed in ("HOME|LAUNCHER_VISIBLE|NA|YES|YES|LE100|LE500",
                      "HOME|OTHER_PACKAGE|YES|NO|YES|LE100|LE100",
                      "HOME|ABSENT|NA|NA|NA|LE5000|LE100",
                      "HOME|ABSENT|NA|NA|NA|"+secret+"|LE100"):
        assert direct_window_diagnostic(win(malformed),False,True)=={"state":"invalid","flags":[],"windows":[]}
    assert "directWindowDiagnostic" not in doze_start_diagnostic(early+"\n"+win(*home_facts),False,True)
    os_facts=("HOME_OS_RESOLVE_OK","HOME_OS|NATIVE_NOT_READY|YES|NO|YES|NA|NA|NA|LE100",
              "HOME_OS|ATM_NOT_HOME|YES|YES|YES|NA|NA|NA|LE500",
              "HOME_OS|PROVED|YES|YES|YES|YES|YES|YES|GT5000")
    os_home=direct_window_diagnostic(win(*facts,*os_facts),False,True)
    assert os_home["state"]=="observed" and os_home["osHomeResolution"]=="HOME_OS_RESOLVE_OK"
    assert os_home["osHome"]==[
        {"osResult":"NATIVE_NOT_READY","sameDecor":"YES","noFocus":"NO","nonResumed":"YES","finalSameDecor":"NA","finalNoFocus":"NA","finalNonResumed":"NA","totalRead":"LE100"},
        {"osResult":"ATM_NOT_HOME","sameDecor":"YES","noFocus":"YES","nonResumed":"YES","finalSameDecor":"NA","finalNoFocus":"NA","finalNonResumed":"NA","totalRead":"LE500"},
        {"osResult":"PROVED","sameDecor":"YES","noFocus":"YES","nonResumed":"YES","finalSameDecor":"YES","finalNoFocus":"YES","finalNonResumed":"YES","totalRead":"GT5000"}]
    for malformed in (win(os_facts[1]),win("HOME_OS_RESOLVE_INVALID",os_facts[2]),
                      win("HOME_OS_RESOLVE_OK","HOME_OS_RESOLVE_INVALID"),
                      win("HOME_OS_RESOLVE_OK","HOME_OS|NATIVE_NOT_READY|YES|YES|YES|NA|NA|NA|LE100"),
                      win("HOME_OS_RESOLVE_OK","HOME_OS|PROVED|YES|YES|YES|YES|NA|YES|LE100"),
                      win("HOME_OS_RESOLVE_OK","HOME_OS|PROVED|NO|YES|YES|YES|YES|YES|LE100"),
                      win("HOME_OS_RESOLVE_OK","HOME_OS|"+secret+"|YES|YES|YES|NA|NA|NA|LE100")):
        bad=direct_window_diagnostic(malformed,False,True)
        assert bad=={"state":"invalid","flags":[],"windows":[]} and secret not in json.dumps(bad)
    assert "directWindowDiagnostic" not in doze_start_diagnostic(early+"\n"+win(*os_facts),False,True)
    assert "directWindowDiagnostic" not in doze_start_diagnostic(early+"\n"+win(*facts),False,True)
    assert direct_window_diagnostic(win(*facts),True,True)["state"]=="unavailable"
    for invalid in (win(secret),win("WINDOW|ONE|APPLICATION|YES|NO|ZERO|YES"),
                    win("WINDOW|ONE|NA|NA|NA|ZERO|NA"),win("WINDOW|ZERO|APPLICATION|YES|YES|ONE|YES"),
                    win("FLAG_INITIAL_ON","FLAG_INITIAL_OFF"),win("FLAG_INITIAL_OFF","FLAG_INITIAL_OFF"),
                    win("OVERFLOW"),"prefix "+win("FLAG_INITIAL_ON"),win("FLAG_INITIAL_ON")+secret):
        bad=direct_window_diagnostic(invalid,False,True)
        assert bad=={"state":"invalid","flags":[],"windows":[]} and secret not in json.dumps(bad)
    rows=tuple(f"WINDOW|ONE|OTHER|{a}|{b}|{n}|{c}" for a in ("YES","NO") for b in ("YES","NO")
               for n in ("ZERO","ONE","MULTIPLE") for c in ("YES","NO"))
    assert direct_window_diagnostic(win(*rows[:16],"OVERFLOW"),False,True)=={"state":"overflow","flags":[],"windows":[]}
    assert direct_window_diagnostic(win(*rows[:17]),False,True)["state"]=="invalid"
    mixed=DOZE_START_STAGES[:2]+DIRECT_DOZE_START_STAGES[2:]
    assert doze_start_diagnostic(marker_rows(mixed),False,True)["checkpointState"]=="invalid"
    assert doze_start_diagnostic("",False,True)["checkpointState"]=="absent"
    assert doze_start_diagnostic(early,True,True)["checkpointState"]=="unavailable"
    assert doze_start_diagnostic(early,False,False)["checkpointState"]=="unavailable"
    many="\n".join("at androidx.test.core.app.ActivityScenario.launchInternal(ActivityScenario.java:"+str(i)+")" for i in range(1,40))
    bounded=doze_start_diagnostic(many,False,True)
    assert len(bounded["frameworkFrames"])==32 and bounded["frameworkFramesTruncated"]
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
