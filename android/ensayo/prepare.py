"""Point one checkout at the runner's own Firebase emulators, or fail."""
import re
import sys
from pathlib import Path

root = Path(sys.argv[1]).resolve()
baseline = sys.argv[2] == "baseline"
main = root / "android/app/src/main"


def swap(path, pairs):
    text = path.read_text()
    for old, new, count in pairs:
        assert text.count(old) == count, (path.name, text.count(old), old)
        text = text.replace(old, new)
    path.write_text(text)


swap(root / "js/firebase-config.js", [("gymm-178fb", "demo-gym-sync", 3)])
swap(main / "AndroidManifest.xml", [('android:usesCleartextTraffic="false"', 'android:usesCleartextTraffic="true"', 1)])
swap(main / "java/es/codeoverdose/gym/data/CloudClient.kt",
     [("https://firestore.googleapis.com/v1/", "http://10.0.2.2:18189/v1/", 2)])
swap(main / "java/es/codeoverdose/gym/data/AuthStore.kt",
     [("https://identitytoolkit.googleapis.com/", "http://10.0.2.2:19099/identitytoolkit.googleapis.com/", 2),
      ("https://securetoken.googleapis.com/", "http://10.0.2.2:19099/securetoken.googleapis.com/", 1)])
if not baseline:
    tests = root / "android/app/src/androidTest/java/es/codeoverdose/gym"
    for path in tests.glob("*.kt"):
        path.write_text(path.read_text().replace("gymm-178fb", "demo-gym-sync"))
    # The emulator need not reproduce the old 0.1 production-only 403.
    swap(tests / "NativeBaselineJourneyTest.kt",
         [("check(failure is ApiFailure && failure.status==403)", "check(failure==null || failure is ApiFailure)", 1)])
    swap(root / "android/live-qa/run-device-journey.sh", [("isolated-gymm-178fb", "isolated-demo-gym-sync", 1)])
    swap(root / "android/live-qa/web-peer.mjs", [("gymm-178fb", "demo-gym-sync", 1)])
# Force the third rest to start this many milliseconds from the alert of the
# second one, with (keep) or without (drop) the wait for that alert to leave.
if not baseline and len(sys.argv) > 4:
    offset, mode = int(sys.argv[3]), sys.argv[4]
    assert mode in ("keep", "drop")
    clock = root / "android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt"
    swap(clock, [("            val three=direct(2,10,two.generation)\n",
                  f"            while(System.currentTimeMillis()<alertDue(two)+({offset}))SystemClock.sleep(5)\n            val three=direct(2,10,two.generation)\n", 1)])
    if mode == "drop":
        swap(clock, [("        fun clearOfAlert(){\n            if(strictLocalInput)return\n", "        fun clearOfAlert(){\n            return\n", 1)])
    print("== FACT third rest forced", offset, mode)
left = [p for p in [*main.rglob("*.kt"), *main.rglob("*.xml"), root / "js/firebase-config.js"]
        if re.search(r"gymm-178fb|https://[a-z]+\.googleapis\.com", p.read_text())]
assert not left, left
print("Checkout uses only local Firebase emulators:", root.name)
