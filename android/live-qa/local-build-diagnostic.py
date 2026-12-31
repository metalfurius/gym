#!/usr/bin/env python3
"""Only the disposable local-variant build; no service/account/device access.

Keep Gradle's actual exit and existing target configuration. A private
ephemeral stacktrace is reduced to known task/cause aliases and numeric
resource/APK integrity receipts before upload, never copied to evidence.
"""
import hashlib
import json
import os
from pathlib import Path
import re
import signal
import subprocess
import sys
import tempfile
import time
import zipfile

COMMAND = (
    "./gradlew", "-Dorg.gradle.jvmargs=-Xmx3072m -Dfile.encoding=UTF-8",
    "-Pgym.timerLocalQa=true", "-Pgym.qaBuildType=timerLocalQa",
    "assembleDebug", "assembleRelease", "assembleTimerLocalQa",
    "assembleTimerLocalQaAndroidTest", "--console=plain", "--stacktrace",
)
VARIANTS = ("Debug", "Release", "TimerLocalQa", "TimerLocalQaAndroidTest")
TASKS = frozenset(":app:" + prefix + variant + suffix
                 for variant in VARIANTS
                 for prefix, suffix in (
                     ("compile", "Kotlin"), ("compile", "JavaWithJavac"),
                     ("merge", "Resources"), ("mergeLibDex", ""),
                     ("mergeProjectDex", ""), ("package", ""),
                     ("assemble", ""), ("lintVitalReport", ""),
                 ))
APK_PATHS = {
    "debug": "app/build/outputs/apk/debug/app-debug.apk",
    "releaseUnsigned": "app/build/outputs/apk/release/app-release-unsigned.apk",
    "localQa": "app/build/outputs/apk/timerLocalQa/app-timerLocalQa.apk",
    "localQaTest": "app/build/outputs/apk/androidTest/timerLocalQa/app-timerLocalQa-androidTest.apk",
}
CAUSES = {
    "org.gradle.api.tasks.TaskExecutionException": "gradleTaskExecution",
    "org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException": "gradleWorkerExecution",
    "org.gradle.internal.exceptions.LocationAwareException": "gradleLocationAware",
    "com.android.build.gradle.tasks.PackageAndroidArtifact$IncrementalSplitterRunnable": "androidPackageSplitter",
    "com.android.builder.packaging.PackagerException": "androidPackager",
    "com.android.builder.packaging.DuplicateFileException": "androidDuplicateFile",
    "java.io.IOException": "io",
    "java.io.FileNotFoundException": "fileNotFound",
    "java.io.EOFException": "endOfFile",
    "java.io.UncheckedIOException": "uncheckedIo",
    "java.nio.file.FileSystemException": "filesystem",
    "java.nio.file.AccessDeniedException": "accessDenied",
    "java.nio.file.NoSuchFileException": "noSuchFile",
    "java.nio.file.FileAlreadyExistsException": "fileAlreadyExists",
    "java.nio.file.ClosedFileSystemException": "closedFilesystem",
    "java.nio.channels.ClosedChannelException": "closedChannel",
    "java.util.zip.ZipException": "zip",
    "java.lang.OutOfMemoryError": "outOfMemory",
    "java.lang.IllegalStateException": "illegalState",
    "java.lang.IllegalArgumentException": "illegalArgument",
    "java.lang.NullPointerException": "nullPointer",
    "java.lang.RuntimeException": "runtime",
    "java.lang.SecurityException": "security",
    "java.lang.InterruptedException": "interrupted",
}
FRAME_METHODS = {
    "com.android.build.gradle.tasks.PackageAndroidArtifact$IncrementalSplitterRunnable":
        ("run", "doExecute", "execute"),
    "com.android.build.gradle.tasks.PackageAndroidArtifact":
        ("doTaskAction", "doFullTaskAction", "doIncrementalTaskAction"),
    "com.android.builder.internal.packaging.IncrementalPackager":
        ("updateFiles", "updateSingleEntry", "close", "updateAssets", "updateJavaResources", "updateDex"),
    "com.android.zipflinger.ZipArchive": ("add", "delete", "close", "open"),
    "com.android.zipflinger.ZipSource": ("select", "close", "getEntries"),
    "com.android.zipflinger.ZipMap": ("from", "parse", "getEntries"),
    "com.android.zipflinger.ZipReader": ("read", "close", "getEntries"),
    "java.util.zip.ZipFile": ("getEntry", "getInputStream", "close"),
    "java.util.zip.ZipFile$Source": ("initCEN", "findEND", "get"),
    "java.io.FileOutputStream": ("write", "writeBytes", "open", "open0", "close"),
    "java.nio.file.Files": ("copy", "move", "newOutputStream", "newByteChannel", "delete"),
    "sun.nio.fs.UnixException": ("translateToIOException", "rethrowAsIOException", "asIOException"),
    "sun.nio.fs.UnixFileSystemProvider": ("newByteChannel", "newFileChannel", "copy", "move"),
    "sun.nio.ch.FileChannelImpl": ("write", "writeInternal", "force", "truncate"),
    "sun.nio.ch.FileDispatcherImpl": ("write", "write0", "force", "force0"),
    "org.gradle.workers.internal.DefaultWorkerExecutor": ("await", "submit"),
}
# Fixed categories only, evaluated exclusively on nested cause lines.
CAUSE_FLAGS = {
    "diskFull": ("no space left on device", "not enough space"),
    "inodeOrFiles": ("too many open files",),
    "heap": ("java heap space", "gc overhead limit exceeded", "direct buffer memory"),
    "nativeThread": ("unable to create native thread",),
    "permission": ("permission denied", "access is denied"),
    "missingFile": ("no such file or directory", "file not found"),
    "existingFile": ("file already exists",),
    "duplicateZipEntry": ("duplicate entry", "duplicate zip"),
    "invalidZip": ("invalid zip", "zip end header not found", "central directory", "bad zip"),
    "crc": ("crc mismatch", "invalid crc"),
    "readOnly": ("read-only file system",),
    "rateLimited": ("status code 429", "too many requests"),
    "ioError": ("input/output error", "i/o error", "broken pipe"),
}
TASK = re.compile(r"^> Task (:app:[A-Za-z0-9]+)(?: (UP-TO-DATE|FROM-CACHE|NO-SOURCE|SKIPPED|FAILED))?$")
CAUSE = re.compile(r"^\s*Caused by: ([A-Za-z0-9_.$]+)(?::[^\r\n]*)?$")
FRAME = re.compile(r"^\s*at (?:[A-Za-z0-9_.]+(?:@[A-Za-z0-9_.+-]+)?/)?([A-Za-z0-9_.$]+)\.([A-Za-z0-9_$<>]+)\([^():\r\n]*:([1-9][0-9]{0,7})\)$")


def summarize(lines):
    known_tasks = {}
    unknown_tasks = unknown_causes = unknown_frames = 0
    causes = []
    frames = []
    flags = {key: False for key in CAUSE_FLAGS}
    nested = False
    count = 0
    capped = False
    for line in lines:
        count += 1
        if count > 100_000:
            capped = True
            break
        if len(line) > 4096:
            continue
        line = line.rstrip("\r\n")
        task = TASK.fullmatch(line)
        if task:
            name, status = task.groups()
            if name in TASKS:
                known_tasks[name] = status or "OBSERVED"
            else:
                unknown_tasks += 1
        cause = CAUSE.fullmatch(line)
        if cause:
            nested = True
            alias = CAUSES.get(cause.group(1))
            if alias is not None and len(causes) < 32:
                causes.append(alias)
            else:
                unknown_causes += 1
            folded = line.lower()
            for key, terms in CAUSE_FLAGS.items():
                flags[key] |= any(term in folded for term in terms)
        elif nested and line.lstrip().startswith("at "):
            frame = FRAME.fullmatch(line)
            if frame and frame.group(2) in FRAME_METHODS.get(frame.group(1), ()) and len(frames) < 20:
                cls, method, lineno = frame.groups()
                frames.append({"class": cls, "method": method, "line": int(lineno)})
            else:
                unknown_frames += 1
    return {
        "tasks": known_tasks,
        "unmappedTaskRecords": unknown_tasks,
        "nestedCauseAliases": causes,
        "unmappedOrExcessCauseRecords": unknown_causes,
        "knownNestedFrames": frames,
        "unmappedOrExcessNestedFrames": unknown_frames,
        "nestedCauseFlags": flags,
        "inputLines": min(count, 100_000),
        "lineLimitReached": capped,
    }


def resources():
    def disk(path):
        try:
            info = os.statvfs(path)
            return {"freeBytes": info.f_bavail * info.f_frsize, "freeInodes": info.f_favail}
        except OSError:
            return None

    result = {"workspace": disk("."), "runnerTemp": disk(os.environ["RUNNER_TEMP"]),
              "memoryAvailableKiB": None}
    try:
        with open("/proc/meminfo", encoding="ascii") as source:
            for line in source:
                match = re.fullmatch(r"MemAvailable:\s+([0-9]+) kB\s*", line)
                if match:
                    result["memoryAvailableKiB"] = int(match.group(1))
                    break
    except OSError:
        pass
    return result


def apk_receipts():
    result = {}
    for label, relative in APK_PATHS.items():
        path = Path(relative).absolute()
        receipt = {"exists": False, "sizeBytes": None, "sha256": None, "crcOk": None, "readError": False}
        result[label] = receipt
        try:
            # Only fixed, ordinary regular build outputs, not redirected/symlink files.
            if path.resolve() != path or not path.is_file():
                continue
            receipt["exists"] = True
            receipt["sizeBytes"] = path.stat().st_size
            sha = hashlib.sha256()
            with path.open("rb") as source:
                for block in iter(lambda: source.read(1024 * 1024), b""):
                    sha.update(block)
            receipt["sha256"] = sha.hexdigest()
            with zipfile.ZipFile(path) as archive:
                receipt["crcOk"] = archive.testzip() is None
        except (OSError, ValueError, RuntimeError, zipfile.BadZipFile):
            receipt["readError"] = True
            if receipt["exists"]:
                receipt["crcOk"] = False
    return result


def apk_integrity(receipts):
    return set(receipts) == set(APK_PATHS) and all(
        item["exists"] is True and item["readError"] is False and
        type(item["sizeBytes"]) is int and item["sizeBytes"] > 0 and
        isinstance(item["sha256"], str) and re.fullmatch(r"[0-9a-f]{64}", item["sha256"]) is not None and
        item["crcOk"] is True for item in receipts.values()
    )


KOTLIN_ERROR = re.compile(r"^e: file://\S{0,300}/android/app/src/([A-Za-z0-9_/.-]{1,200}\.kt):(\d{1,6}):(\d{1,5}) ([ -~]{1,240})")


def kotlin_errors(lines, limit=12):
    """Compiler positions and messages of this public source tree only.
    No arguments, absolute paths, environment, stack or task output."""
    found = []
    for line in lines:
        match = KOTLIN_ERROR.match(line)
        if match and len(found) < limit:
            text = re.sub(r"(?:file:|[A-Za-z]:)?[/\\][^\s'\"]+", "(path)", match[4])
            found.append(f"{match[1]}:{match[2]}:{match[3]} {text}")
    return found


def write_receipt(path, receipt):
    # Evidence contains fixed shape and bounded numbers/aliases, even on failure.
    with path.open("w", encoding="utf-8") as destination:
        json.dump(receipt, destination, sort_keys=True, indent=2)
        destination.write("\n")
        destination.flush()
        os.fsync(destination.fileno())


class BuildInterrupted(Exception):
    def __init__(self, signum):
        self.signum = signum


def interrupted(signum, _frame):
    raise BuildInterrupted(signum)


def main():
    os.umask(0o077)
    runner_temp = Path(os.environ["RUNNER_TEMP"])
    if not runner_temp.is_absolute() or not Path("./gradlew").is_file():
        return 1
    evidence = runner_temp / "gym-local-timer-evidence"
    evidence.mkdir(parents=True, exist_ok=True)
    destination = evidence / "local-build-diagnostic.json"
    if destination.exists():
        return 1
    before = resources()
    receipt = {"localBuildOnly": True, "stage": "build-started", "resourcesBefore": before,
               "requestedGradleJvmArgsArgument": COMMAND[1],
               "gradleExit": None, "elapsedMs": None}
    write_receipt(destination, receipt)
    started = time.monotonic_ns()
    status = 1
    compiler = []
    try:
        # The raw file is never in an artifact directory or printed, even on
        # Gradle error. Dispose it after extracting only allowlisted evidence.
        with tempfile.TemporaryDirectory(prefix="gym-local-build-private-", dir=runner_temp) as private:
            raw = Path(private) / "gradle.raw"
            try:
                with raw.open("wb") as output:
                    completed = subprocess.run(COMMAND, stdout=output, stderr=subprocess.STDOUT, check=False)
                    status = completed.returncode if completed.returncode >= 0 else 128 - completed.returncode
            except BuildInterrupted as error:
                status = 128 + error.signum
            except OSError:
                status = 1
            receipt.update(stage="build-finished", gradleExit=status,
                           elapsedMs=(time.monotonic_ns() - started) // 1_000_000)
            # Persist the actual exit before best-effort evidence collection.
            write_receipt(destination, receipt)
            diagnostic_failed = False
            try:
                receipt.update(resourcesAfter=resources(), apks=apk_receipts())
                receipt["apkIntegrityVerified"] = apk_integrity(receipt["apks"])
                if status == 0 and not receipt["apkIntegrityVerified"]:
                    receipt["diagnosticIncomplete"] = True
                    diagnostic_failed = True
                with raw.open("r", encoding="utf-8", errors="replace") as source:
                    receipt["gradle"] = summarize(source)
                if status:
                    with raw.open("r", encoding="utf-8", errors="replace") as source:
                        compiler = kotlin_errors(source)
            except Exception:
                receipt["diagnosticReadFailed"] = True
                diagnostic_failed = True
            write_receipt(destination, receipt)
        if diagnostic_failed:
            print("Local build diagnostic could not collect a complete bounded receipt.")
            return status or 1
    except BuildInterrupted as error:
        return status if status else 128 + error.signum
    except Exception:
        # Preserve actual Gradle failure even if receipt/cleanup failed.
        print("Local build diagnostic could not persist or clean its private capture.")
        return status or 1
    print("Local build exit:", status,
          "known task statuses:", json.dumps(receipt.get("gradle", {}).get("tasks", {}), sort_keys=True))
    if status:
        print("Local build nested cause aliases:", json.dumps(receipt.get("gradle", {}).get("nestedCauseAliases", [])),
              "known flags:", json.dumps(receipt.get("gradle", {}).get("nestedCauseFlags", {}), sort_keys=True))
        for error in compiler:
            print("Local build Kotlin error:", error)
    return status


def verify_local_heap_command():
    # The only build change is one fixed Gradle JVM property argument. In
    # particular the embedded space belongs inside a single process argv.
    assert COMMAND == (
        "./gradlew", "-Dorg.gradle.jvmargs=-Xmx3072m -Dfile.encoding=UTF-8",
        "-Pgym.timerLocalQa=true", "-Pgym.qaBuildType=timerLocalQa",
        "assembleDebug", "assembleRelease", "assembleTimerLocalQa",
        "assembleTimerLocalQaAndroidTest", "--console=plain", "--stacktrace",
    )


def verify_failure_unchanged():
    # Synthetic process boundary only: never launch Gradle during self-test.
    from contextlib import redirect_stdout
    import io
    from unittest.mock import patch

    private_marker = "PRIVATE_HEAP_FAILURE_DO_NOT_EMIT"
    calls = []

    def fail_build(command, *, stdout, stderr, check):
        calls.append(command)
        assert command == COMMAND and stderr == subprocess.STDOUT and check is False
        stdout.write((
            "> Task :app:packageRelease FAILED\n"
            "Caused by: java.lang.OutOfMemoryError: Java heap space " + private_marker + "\n"
        ).encode())
        return subprocess.CompletedProcess(command, 42)

    original_cwd = Path.cwd()
    original_umask = os.umask(0o077)
    try:
        with tempfile.TemporaryDirectory(prefix="gym-heap-command-test-") as temporary:
            root = Path(temporary).absolute()
            (root / "gradlew").touch()
            os.chdir(root)
            output = io.StringIO()
            with (patch.dict(os.environ, {"RUNNER_TEMP": str(root)}),
                  patch.object(subprocess, "run", side_effect=fail_build), redirect_stdout(output)):
                assert main() == 42
            assert calls == [COMMAND]
            receipt_path = root / "gym-local-timer-evidence" / "local-build-diagnostic.json"
            serialized = receipt_path.read_text(encoding="utf-8")
            receipt = json.loads(serialized)
            assert receipt["requestedGradleJvmArgsArgument"] == (
                "-Dorg.gradle.jvmargs=-Xmx3072m -Dfile.encoding=UTF-8")
            assert receipt["gradleExit"] == 42 and receipt["stage"] == "build-finished"
            assert receipt["apkIntegrityVerified"] is False
            assert receipt["gradle"]["tasks"] == {":app:packageRelease": "FAILED"}
            assert receipt["gradle"]["nestedCauseAliases"] == ["outOfMemory"]
            assert receipt["gradle"]["nestedCauseFlags"]["heap"] is True
            assert private_marker not in serialized and private_marker not in output.getvalue()
            assert sorted(path.name for path in root.iterdir()) == ["gradlew", "gym-local-timer-evidence"]
            assert sorted(path.name for path in receipt_path.parent.iterdir()) == [receipt_path.name]
            os.chdir(original_cwd)
    finally:
        os.chdir(original_cwd)
        os.umask(original_umask)


def self_test():
    verify_local_heap_command()
    verify_failure_unchanged()
    marker = "PRIVATE_DO_NOT_EMIT"
    sample = [
        "> Task :app:compileReleaseKotlin\n",
        "> Task :app:packageRelease FAILED\n",
        f"> Task :app:{marker}\n",
        f"Caused by: java.nio.file.FileSystemException: /{marker}: No space left on device\n",
        "    at java.base/sun.nio.fs.UnixException.translateToIOException(UnixException.java:92)\n",
        f"    at private.{marker}.secret(Account.java:12)\n",
        f"Caused by: private.{marker}: {marker}\n",
        f"random untrusted log {marker}\n",
    ]
    info = summarize(sample)
    encoded = json.dumps(info)
    assert marker not in encoded
    assert info["tasks"] == {":app:compileReleaseKotlin": "OBSERVED", ":app:packageRelease": "FAILED"}
    assert info["nestedCauseAliases"] == ["filesystem"]
    assert info["nestedCauseFlags"]["diskFull"] is True
    assert info["knownNestedFrames"] == [{"class": "sun.nio.fs.UnixException", "method": "translateToIOException", "line": 92}]
    assert info["unmappedOrExcessCauseRecords"] == 1
    assert info["unmappedOrExcessNestedFrames"] == 1
    long = summarize(["Caused by: java.io.IOException\n"] * 50 +
                     ["    at java.nio.file.Files.copy(Files.java:1)\n"] * 50)
    assert len(long["nestedCauseAliases"]) == 32 and len(long["knownNestedFrames"]) == 20
    assert long["unmappedOrExcessCauseRecords"] == 18 and long["unmappedOrExcessNestedFrames"] == 30
    assert not any(summarize(["No space left on device before nested cause\n"])["nestedCauseFlags"].values())
    valid = {label: {"exists": True, "readError": False, "sizeBytes": 1,
                     "sha256": "a" * 64, "crcOk": True} for label in APK_PATHS}
    assert apk_integrity(valid)
    assert not apk_integrity({k: v for k, v in valid.items() if k != "releaseUnsigned"})
    for rejected in ({"exists": False}, {"readError": True}, {"sizeBytes": 0},
                     {"sha256": None}, {"crcOk": False}):
        assert not apk_integrity({**valid, "releaseUnsigned": {**valid["releaseUnsigned"], **rejected}})
    source = "e: file:///home/runner/work/gym/gym/android/app/src/test/java/A.kt:12:3 Unresolved reference 'x'.\n"
    assert kotlin_errors([source]) == ["test/java/A.kt:12:3 Unresolved reference 'x'."]
    assert len(kotlin_errors([source] * 40)) == 12
    assert "/home/" not in kotlin_errors([source.replace("'x'", "in /home/runner/work/private.kt")])[0]
    assert kotlin_errors(["w: file:///a/android/app/src/A.kt:1:1 note\n", "e: secret /home/runner/private\n",
                          "e: file:///home/runner/other/A.kt:1:1 text\n", "    at a.b(C.kt:1)\n"]) == []
    print("Local build diagnostic allowlist and APK receipt self-test passed")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        self_test()
    elif not sys.argv[1:]:
        signal.signal(signal.SIGINT, interrupted)
        signal.signal(signal.SIGTERM, interrupted)
        try:
            sys.exit(main())
        except BuildInterrupted as error:
            sys.exit(128 + error.signum)
        except Exception:
            # Never emit a traceback (possibly including raw paths/arguments).
            print("Local build diagnostic failed before completion.")
            sys.exit(1)
    else:
        sys.exit(1)
