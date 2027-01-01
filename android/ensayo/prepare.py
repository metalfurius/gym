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
# Reproduce the live failure: cut the network in the middle of the first sync.
if not baseline and sys.argv[3] == "yes":
    swap(root / "android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt",
         [("            waitReal(45000){onMain{_,vm->!vm.state.busy && !vm.state.syncing}}\n            offline(true)\n", "            offline(true)\n", 1)])
    print("== FACT first synchronisation is cut")
left = [p for p in [*main.rglob("*.kt"), *main.rglob("*.xml"), root / "js/firebase-config.js"]
        if re.search(r"gymm-178fb|https://[a-z]+\.googleapis\.com", p.read_text())]
assert not left, left
print("Checkout uses only local Firebase emulators:", root.name)
