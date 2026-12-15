#!/usr/bin/env python3
"""Temporarily exercise the installed Motorola tethering module's legacy route path.
Restore the original DeviceConfig entry even when the diagnostic fails.
"""
from pathlib import Path
import json
import subprocess
import sys
from device import ADB, verify

root = Path(__file__).resolve().parents[1]
key = "tethering_and_p2p_go_local_agent"
verify()
def command(*args, required=True):
    r = subprocess.run(ADB + list(args), capture_output=True, text=True, timeout=12)
    if required and r.returncode: raise RuntimeError(r.stderr or r.stdout)
    return r.stdout.strip()

entries = command("shell", "device_config", "list", "tethering").splitlines()
original = next((line.split("=", 1)[1] for line in entries if line.startswith(key + "=")), None)
snapshot = root / "build/tethering-flag-original.json"
snapshot.parent.mkdir(exist_ok=True)
snapshot.write_text(json.dumps({"key": key, "original": original}, indent=2) + "\n")
try:
    command("shell", "device_config", "put", "tethering", key, "-1")
    actual = command("shell", "device_config", "get", "tethering", key)
    if actual != "-1": raise RuntimeError("Flag write was not applied")
    print(f"TEMPORARY {key}=-1; original={original!r}", flush=True)
    subprocess.run([sys.executable, str(root / "tools/test_usb_ethernet_conflict.py"), "--reserve", "--address-only"], cwd=root, check=True)
finally:
    # The nested runner tears down networking. Restore the rollout flag exactly.
    if original is None:
        command("shell", "device_config", "delete", "tethering", key)
    else:
        command("shell", "device_config", "put", "tethering", key, original)
    actual = command("shell", "device_config", "get", "tethering", key)
    print(f"RESTORED {key}={actual}", flush=True)
    expected = "null" if original is None else original
    if actual != expected: raise RuntimeError("Original flag value was not restored")
