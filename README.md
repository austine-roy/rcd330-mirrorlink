# RCD330 MirrorLink

The main branch contains the current experimental Android app, USB helper, tests and build tools. It includes later session controls, Maps shortcuts and an optional LG MirrorDrive launcher. The launcher does not transfer certification.

The [working display and audio APK](https://github.com/austine-roy/rcd330-mirrorlink/releases/tag/working-audio) is an earlier binary from car test 26. Its exact source snapshot was unavailable. The release tag points to the archive commit. Building main produces a different APK.

## Build locally

Use Python 3, a JDK with javac, and Android SDK Build Tools 36.0.0 with platforms/android-37.0/android.jar. Set JAVA_HOME and ANDROID_HOME if the macOS defaults do not apply.

```sh
python3 tools/build_usb_helper.py
python3 tools/build.py
```

The build creates build/mirrorlink-lab.apk and verifies its signature. A fresh checkout generates a local debug signing key. Android requires a matching signing key for updates to existing installations.

Run desktop tests with `python3 tools/test.py`. No phone is required to build. Device scripts require a local primary-device.json with serial, device and model fields. Keep it private. The legacy NCM overlay is Xiaomi-only and must stay off the Motorola.

See third_party for dependency notices and licenses. The bundled navigation certificate is a public test asset and grants no driving approval.
