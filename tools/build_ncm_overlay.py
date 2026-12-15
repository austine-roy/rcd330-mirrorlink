#!/usr/bin/env python3
"""Build an experimental system-partition RRO. Does not install or activate it."""
from build import ROOT, OUT, BT, ANDROID, run

out = OUT / "ncm-overlay"
out.mkdir(parents=True, exist_ok=True)
run(BT / "aapt2", "compile", "--dir", ROOT / "overlays/ncm/res", "-o", out / "resources.zip")
run(BT / "aapt2", "link", "-I", ANDROID, "--manifest", ROOT / "overlays/ncm/AndroidManifest.xml", "--auto-add-overlay", "-o", out / "unsigned.apk", out / "resources.zip")
run(BT / "zipalign", "-f", "4", out / "unsigned.apk", out / "aligned.apk")
key = OUT / "debug.keystore"
if not key.exists():
    raise SystemExit("Run tools/build.py first to create the development signing key")
apk = out / "mirrorlink-ncm-overlay.apk"
run(BT / "apksigner", "sign", "--ks", key, "--ks-pass", "pass:android", "--out", apk, out / "aligned.apk")
run(BT / "apksigner", "verify", "--verbose", apk)
print(f"Built only; system installation and runtime behavior untested: {apk}")
