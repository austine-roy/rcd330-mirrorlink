#!/usr/bin/env python3
"""Build the discovery APK using the installed Android SDK/JDK."""
import os
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SDK = Path(os.environ.get("ANDROID_HOME", str(Path.home() / "Library/Android/sdk")))
JAVA = Path(os.environ["JAVA_HOME"]) if os.environ.get("JAVA_HOME") else Path(subprocess.check_output(["/usr/libexec/java_home"], text=True).strip())
BT = SDK / "build-tools/36.0.0"
ANDROID = SDK / "platforms/android-37.0/android.jar"
OUT = ROOT / "build"
ENV = {**os.environ, "JAVA_HOME": str(JAVA), "PATH": str(JAVA / "bin") + os.pathsep + os.environ["PATH"]}

def run(*args):
    subprocess.run([str(a) for a in args], cwd=ROOT, env=ENV, check=True)

def main():
    for required in [BT / "aapt", BT / "d8", BT / "apksigner", ANDROID, JAVA / "bin/javac"]:
        if not required.exists():
            raise SystemExit(f"Missing build dependency: {required}")
    OUT.mkdir(exist_ok=True)
    for folder in [OUT / "classes", OUT / "dex"]:
        if folder.exists():
            shutil.rmtree(folder)
        folder.mkdir()
    sources = sorted((ROOT / "app/src/main/java").rglob("*.java"))
    if not (OUT / "usb-helper/classes.dex").exists():
        raise SystemExit("Run python3 tools/build_usb_helper.py before building the app")
    deps=sorted((ROOT / "third_party/shizuku").glob("*.jar"))
    checks=json.loads((ROOT / "third_party/shizuku/checksums.json").read_text())
    for dep in deps:
        if hashlib.sha256(dep.read_bytes()).hexdigest()!=checks.get(dep.name):
            raise SystemExit("Shizuku dependency checksum mismatch: "+dep.name)
    classpath=os.pathsep.join(str(p) for p in [ANDROID,*deps])
    run(JAVA / "bin/javac", "--release", "8", "-classpath", classpath, "-d", OUT / "classes", *sources)
    run(JAVA / "bin/jar", "cf", OUT / "classes.jar", "-C", OUT / "classes", ".")
    run(BT / "d8", "--min-api", "26", "--lib", ANDROID, "--output", OUT / "dex", OUT / "classes.jar", *deps)
    unsigned = OUT / "unsigned.apk"
    run(BT / "aapt", "package", "-f", "-S", ROOT / "app/src/main/res", "-M", ROOT / "app/src/main/AndroidManifest.xml", "-I", ANDROID, "-F", unsigned)
    with zipfile.ZipFile(unsigned, "a", zipfile.ZIP_DEFLATED) as apk:
        apk.write(OUT / "dex/classes.dex", "classes.dex")
        apk.write(OUT / "usb-helper/classes.dex", "assets/usb-helper.dex")
        apk.write(ROOT / "app/src/main/assets/navigation-test.cer", "assets/navigation-test.cer")
    run(BT / "zipalign", "-f", "4", unsigned, OUT / "aligned.apk")
    key = OUT / "debug.keystore"
    if not key.exists():
        run(JAVA / "bin/keytool", "-genkeypair", "-keystore", key, "-storepass", "android", "-keypass", "android", "-alias", "androiddebugkey", "-dname", "CN=MirrorLink Lab Debug", "-keyalg", "RSA", "-validity", "10000")
    apk = OUT / "mirrorlink-lab.apk"
    run(BT / "apksigner", "sign", "--ks", key, "--ks-pass", "pass:android", "--out", apk, OUT / "aligned.apk")
    run(BT / "apksigner", "verify", "--verbose", apk)
    print(f"APK: {apk}")

if __name__ == "__main__":
    main()
