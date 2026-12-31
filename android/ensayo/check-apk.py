"""No code file of a rehearsal APK may name the real project or services."""
import sys
import zipfile

for name in sys.argv[1:]:
    with zipfile.ZipFile(name) as apk:
        code = b"".join(apk.read(x) for x in apk.namelist() if x.endswith(".dex"))
    for word in (b"gymm-178fb", b"https://firestore.googleapis.com", b"https://identitytoolkit.googleapis.com", b"https://securetoken.googleapis.com"):
        assert word not in code, (name, word)
    assert b"demo-gym-sync" in code, name
    print("Local-only APK:", name.rsplit("/", 1)[-1])
