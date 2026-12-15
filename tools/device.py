"""Explicit primary-device selection for project ADB utilities."""
import json
from pathlib import Path
import subprocess

CONFIG = json.loads((Path(__file__).resolve().parents[1] / "primary-device.json").read_text())
ADB = ["adb", "-s", CONFIG["serial"]]

def verify():
    actual = subprocess.check_output(ADB + ["shell", "getprop", "ro.product.device"], text=True).strip()
    if actual != CONFIG["device"]:
        raise SystemExit(f"Wrong primary device: expected {CONFIG['device']}, got {actual!r}")

if __name__ == "__main__":
    verify()
    print(f"Primary: {CONFIG['model']} ({CONFIG['serial']})")
