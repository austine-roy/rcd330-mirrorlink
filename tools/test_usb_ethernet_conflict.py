#!/usr/bin/env python3
"""Bounded primary-phone experiment; restores Ethernet enabled and MTP+ADB.

Requires the inspected baseline Ethernet service to be enabled and no external
Ethernet adapters on the phone. Does not flash or request root.
"""
import re
import socket
import subprocess
import threading
import time
import sys
from pathlib import Path
from device import ADB, CONFIG, verify

root = Path(__file__).resolve().parents[1]
transcript = []
helper = "/data/local/tmp/mirrorlink-network-v2.dex"
static_mode = "--static" in sys.argv
address_only = "--address-only" in sys.argv or static_mode
address_process = None
reservation_process = None
reserve = "--reserve" in sys.argv

def adb(*args, required=True, timeout=12):
    r = subprocess.run(ADB + list(args), capture_output=True, text=True, timeout=timeout)
    if r.stdout.strip():
        transcript.append(r.stdout.strip())
        print(r.stdout.strip(), flush=True)
    if required and r.returncode:
        raise RuntimeError(r.stderr.strip() or f"ADB exit {r.returncode}")
    return r.stdout

def ready():
    for _ in range(12):
        r = subprocess.run(ADB + ["get-state"], capture_output=True, text=True, timeout=3)
        if r.stdout.strip() == "device": return
        time.sleep(.5)
    raise RuntimeError("Primary phone did not reconnect")

def run_helper(name, operation):
    return adb("shell", f"CLASSPATH={helper} app_process /system/bin {name} {operation}", required=False)

verify()
baseline = adb("shell", "dumpsys", "ethernet")
if "Ethernet State: enabled" not in baseline:
    raise SystemExit("Requires known enabled Ethernet baseline")
interface_names = re.findall(r"^    ([a-z]+\d+):NetworkInterfaceState", baseline, re.M)
if any(name != "usb0" for name in interface_names):
    raise SystemExit("Other Ethernet interfaces present; refusing global toggle")
try:
    if (not address_only and not reserve) or "--disable-ethernet" in sys.argv:
        disabled = run_helper("EthernetControl", "disable")
        if "ETHERNET_REQUEST=disable" not in disabled:
            raise RuntimeError("Ethernet disable not accepted")
    run_helper("TetheringProbe", "stop")
    ready()
    adb("shell", f"rm -f /data/local/tmp/mirrorlink-ncm.stop; nohup env CLASSPATH={helper} app_process /system/bin TetheringProbe probe >/data/local/tmp/mirrorlink-ncm.log 2>&1 </dev/null &")
    time.sleep(3)
    ready()
    if reserve:
        adb("shell", "rm -f /data/local/tmp/mirrorlink-ethernet.stop")
        reservation_process = subprocess.Popen(ADB + ["shell", f"CLASSPATH={helper} app_process /system/bin EthernetControl reserve"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        time.sleep(2)
        adb("shell", "dumpsys", "ethernet")
    if address_only:
        state = subprocess.check_output(ADB + ["shell", "dumpsys", "tethering"], text=True, timeout=10)
        addresses = re.findall(r"iface=usb0 state=LOCAL_ONLY lp=\{InterfaceName: usb0 LinkAddresses: \[ (10\.[0-9.]+/24)", state)
        if not addresses: raise RuntimeError("No reported local-only IPv4 address to test")
        if static_mode:
            adb("shell", "rm -f /data/local/tmp/mirrorlink-static.stop")
        command = f"EthernetControl static {addresses[-1]}" if static_mode else f"UsbNetworkHelper address-only usb0 {addresses[-1]}"
        address_process = subprocess.Popen(ADB + ["shell", f"CLASSPATH={helper} app_process /system/bin {command}"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        time.sleep(2)
    adb("shell", "ip -brief addr show usb0")
    adb("shell", "am", "instrument", "-w", "dev.mirrorlink.lab/.NetworkDiagnostics", timeout=15)
    ports = subprocess.check_output(["/usr/sbin/networksetup", "-listallhardwareports"], text=True)
    blocks = [b for b in ports.split("\n\n") if ("Hardware Port: " + CONFIG["model"]).lower() in b.lower()]
    interfaces = [re.search(r"^Device: (en[0-9]+)$", b, re.M) for b in blocks]
    interfaces = [m.group(1) for m in interfaces if m]
    if len(interfaces) != 1: raise RuntimeError("Cannot identify the primary phone's Mac USB interface")
    host_state = subprocess.check_output(["/sbin/ifconfig", interfaces[0]], text=True)
    match = re.search(r"\binet (\d+\.\d+\.\d+\.\d+)", host_state)
    if match:
        host = match.group(1)
        server = socket.socket()
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind((host, 49153)); server.listen(1); server.settimeout(8)
        def echo():
            try:
                connection, peer = server.accept()
                with connection:
                    connection.settimeout(3)
                    data = connection.recv(128); connection.sendall(data)
                    transcript.append(f"MAC_ECHO {peer}: {data!r}")
            except OSError as error:
                transcript.append(f"MAC_ECHO {error}")
            finally: server.close()
        thread = threading.Thread(target=echo); thread.start()
        try:
            adb("shell", "am", "instrument", "-w", "-e", "peer", host, "dev.mirrorlink.lab/.NetworkDiagnostics", timeout=15)
        finally:
            thread.join(9); server.close()
finally:
    if address_process is not None:
        if static_mode:
            adb("shell", "touch /data/local/tmp/mirrorlink-static.stop", required=False)
        try:
            output = address_process.communicate(timeout=35)[0]
            transcript.append(output); print(output, flush=True)
        except subprocess.TimeoutExpired:
            transcript.append("Address helper did not exit; proceeding with independent interface teardown")
    if reservation_process is not None:
        adb("shell", "touch /data/local/tmp/mirrorlink-ethernet.stop", required=False)
        try:
            output = reservation_process.communicate(timeout=10)[0]
            transcript.append(output); print(output, flush=True)
        except subprocess.TimeoutExpired:
            transcript.append("Reservation helper did not exit; verify request count after teardown")
    ready()
    if static_mode:
        run_helper("EthernetControl", "restore")
    run_helper("TetheringProbe", "stop")
    ready()
    run_helper("EthernetControl", "enable")
    adb("shell", "svc", "usb", "setFunctions", "mtp", required=False)
    ready()
    adb("shell", "getprop sys.usb.config; getprop sys.usb.state")
    adb("shell", "dumpsys", "ethernet")
    (root / "build/ethernet-conflict.txt").write_text("\n\n".join(transcript) + "\n")
