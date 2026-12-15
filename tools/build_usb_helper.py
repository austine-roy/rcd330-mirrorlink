#!/usr/bin/env python3
from pathlib import Path
from build import ROOT, OUT, JAVA, BT, ANDROID, run

out = OUT / "usb-helper"
out.mkdir(parents=True, exist_ok=True)
classes = out / "classes"
classes.mkdir(exist_ok=True)
run(JAVA / "bin/javac", "--release", "8", "-classpath", ANDROID, "-d", classes, ROOT / "tools/UsbNetworkHelper.java", ROOT / "tools/TetheringProbe.java", ROOT / "tools/EthernetControl.java", ROOT / "tools/AppReservation.java", ROOT / "tools/TransportDiagnostics.java")
run(JAVA / "bin/jar", "cf", out / "helper.jar", "-C", classes, ".")
run(BT / "d8", "--min-api", "26", "--lib", ANDROID, "--output", out, out / "helper.jar")
print(out / "classes.dex")
