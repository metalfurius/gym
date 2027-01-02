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
# Wear test: open the rest options 120 times, each just after a new rest.
if not baseline and sys.argv[3:4] == ["stress"]:
    clock = root / "android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt"
    swap(clock, [('            menu("Cambiar duración de este descanso");restDialog(45,"Reiniciar")\n            val longThird=current(2,45,three.generation)',
                  """            var worn=three
            repeat(120){turn->
                val started=onMain{_,vm->vm.restAction(es.codeoverdose.gym.timer.RestAction(
                    es.codeoverdose.gym.timer.RestTarget(uid,checkNotNull(vm.state.ownerGeneration),capture,0,2),worn.fence(),es.codeoverdose.gym.timer.RestOperation.RESTART,45L))}
                check(started){"Wear restart refused"}
                worn=current(2,45,worn.generation)
                SystemClock.sleep((turn*37L)%400L)
                report=report.with("wornTurns" to JsonPrimitive(turn))
                click(button("Opciones de descanso"))
                try{waitReal{runCatching{tree().exactButtonControl(button("Cambiar duración de este descanso"))!=null}.getOrDefault(false)}}
                catch(e:Throwable){optionsTouch?.let{report=report.with("optionsTouch" to it.with("windowsAtFailure" to otherWindows()))}
                    report=report.with("wornFailure" to JsonPrimitive(turn));throw e}
                check(device.pressKeyCode(KeyEvent.KEYCODE_BACK));waitReal{owned()}
            }
            record("three-sets-verified","wornTurns" to JsonPrimitive(120))
            menu("Cambiar duración de este descanso");restDialog(45,"Reiniciar")
            val longThird=current(2,45,worn.generation)""", 1)])
    print("== FACT wear test of the rest options")
left = [p for p in [*main.rglob("*.kt"), *main.rglob("*.xml"), root / "js/firebase-config.js"]
        if re.search(r"gymm-178fb|https://[a-z]+\.googleapis\.com", p.read_text())]
assert not left, left
print("Checkout uses only local Firebase emulators:", root.name)
