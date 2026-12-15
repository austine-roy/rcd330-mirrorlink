#!/usr/bin/env python3
"""Reserve Ethernet in the app before NCM initialization, without root."""
from pathlib import Path
import re
import socket
import subprocess
import threading
import time
from device import ADB, CONFIG, verify

root = Path(__file__).resolve().parents[1]
helper = "/data/local/tmp/mirrorlink-app-reservation.dex"
log = []
def adb(*args, required=True, timeout=12):
    r = subprocess.run(ADB + list(args), capture_output=True, text=True, timeout=timeout)
    message = (r.stdout + r.stderr).strip()
    if message: print(message, flush=True); log.append(message)
    if required and r.returncode: raise RuntimeError(message)
    return r.stdout
def ready():
    for _ in range(20):
        r = subprocess.run(ADB + ["get-state"], capture_output=True, text=True, timeout=3)
        if r.stdout.strip() == "device": return
        time.sleep(.5)
    raise RuntimeError("Primary ADB device did not return")
def run(name, op, required=True):
    return adb("shell", f"CLASSPATH={helper} app_process /system/bin {name} {op}", required=required)

verify()
config = adb("shell", "getprop", "sys.usb.config").strip()
ethernet = adb("shell", "dumpsys", "ethernet")
if config != "mtp,adb" or "Tethered interface requests: 0" not in ethernet:
    raise SystemExit("Expected clean MTP+ADB baseline with zero reservations")
names = re.findall(r"^    ([a-z]+\d+):NetworkInterfaceState", ethernet, re.M)
if any(name != "usb0" for name in names):
    raise SystemExit("Other Ethernet interfaces present; refusing server reservation")
initial = run("AppReservation", "diagnose")
pid = re.search(r"PID=(\d+)", initial).group(1)
try:
    reserved = run("AppReservation", "reserve")
    if "APP_RESERVATION=reserve" not in reserved: raise RuntimeError("No reservation confirmation")
    adb("shell", "dumpsys", "ethernet")
    adb("shell", f"rm -f /data/local/tmp/mirrorlink-ncm.stop; nohup env CLASSPATH={helper} app_process /system/bin TetheringProbe probe >/data/local/tmp/mirrorlink-ncm.log 2>&1 </dev/null &")
    time.sleep(3); ready()
    adb("shell", "ip -brief addr show usb0; ip route show table all | toybox grep usb0")
    adb("shell", "dumpsys", "ethernet")
    report = run("AppReservation", "diagnose")
    if f"PID={pid}" not in report: raise RuntimeError("App callback owner changed across USB transition")
    tethering = subprocess.check_output(ADB + ["shell", "dumpsys", "tethering"], text=True, timeout=10)
    start = tethering.find("  Tether state:")
    state = tethering[start:start+280]
    print(state, flush=True); log.append(state)
    if "Upstream wanted: false" not in state: raise RuntimeError("Expected local-only session")
    ports = subprocess.check_output(["/usr/sbin/networksetup", "-listallhardwareports"], text=True)
    blocks = [b for b in ports.split("\n\n") if ("Hardware Port: " + CONFIG["model"]).lower() in b.lower()]
    if len(blocks) != 1: raise RuntimeError("Cannot identify Motorola USB Ethernet interface")
    interface = re.search(r"^Device: (en\d+)$", blocks[0], re.M).group(1)
    host = None
    for _ in range(12):
        text = subprocess.check_output(["/sbin/ifconfig", interface], text=True)
        m = re.search(r"\binet (10\.[0-9.]+)", text)
        if m: host = m.group(1); break
        time.sleep(1)
    if host is None: raise RuntimeError("No private IPv4 DHCP lease on Mac")
    server = socket.socket(); server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind((host, 49153)); server.listen(4); server.settimeout(1)
    stop = threading.Event()
    def echo():
        count = 0
        while not stop.is_set() and count < 2:
            try:
                client, peer = server.accept()
                with client:
                    client.settimeout(3); data = client.recv(128); client.sendall(data)
                    log.append(f"MAC_ECHO {peer}: {data!r}"); count += 1
            except socket.timeout: continue
            except OSError: break
    thread = threading.Thread(target=echo); thread.start()
    try:
        outcome = run("AppReservation", "diagnose " + host)
        if "NETWORK_TCP_PASS" not in outcome or "DIRECT_TCP_PASS" not in outcome:
            raise RuntimeError("App TCP echo did not pass both paths")
    finally: stop.set(); thread.join(4); server.close()
finally:
    ready()
    run("TetheringProbe", "stop", required=False); ready()
    run("AppReservation", "release", required=False)
    adb("shell", "svc", "usb", "setFunctions", "mtp", required=False); ready()
    usb = adb("shell", "getprop sys.usb.config; getprop sys.usb.state")
    restored = adb("shell", "dumpsys", "ethernet")
    (root / "build/pre-reservation.txt").write_text("\n\n".join(log) + "\n")
    if usb.strip().splitlines() != ["mtp,adb", "mtp,adb"] or "Tethered interface requests: 0" not in restored:
        raise RuntimeError("USB/reservation cleanup verification failed")
