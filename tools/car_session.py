#!/usr/bin/env python3
"""Arm, stop, inspect or export a bounded rootless parked head-unit session."""
import argparse
import re
import subprocess
import time
import uuid
from pathlib import Path
from device import ADB, verify

ROOT = Path(__file__).resolve().parents[1]
HELPER = "/data/local/tmp/mirrorlink-app-reservation.dex"


def adb(*args, required=True, timeout=15):
    result = subprocess.run(ADB + list(args), capture_output=True, text=True, timeout=timeout)
    if required and result.returncode:
        raise RuntimeError((result.stdout + result.stderr).strip())
    return result.stdout.strip()


def helper(name, action, required=True):
    return adb("shell", f"CLASSPATH={HELPER} app_process /system/bin {name} {action}", required=required)


def ready(seconds=15):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if adb("get-state", required=False, timeout=3) == "device":
            return
        time.sleep(.4)
    raise RuntimeError("Reconnect the primary Motorola to the Mac to complete cleanup")


def stop():
    adb("shell", "touch /data/local/tmp/mirrorlink-ncm.stop", required=False)
    helper("AppReservation", "car-stop", required=False)
    time.sleep(3)
    ready()
    helper("TetheringProbe", "stop", required=False)
    ready()
    helper("AppReservation", "release", required=False)
    adb("shell", "svc usb setFunctions mtp", required=False)
    ready()
    for _ in range(10):
        usb = adb("shell", "getprop sys.usb.config; getprop sys.usb.state").splitlines()
        eth = adb("shell", "dumpsys ethernet")
        if usb == ["mtp,adb", "mtp,adb"] and "Tethered interface requests: 0" in eth:
            print("CAR_CLEANUP_PASS MTP+ADB restored; zero reservations")
            return
        time.sleep(.5)
    raise RuntimeError("USB cleanup not verified; inspect dumpsys usb/ethernet")


def arm(pre_attach=False, mirrorlink_ip=False, home_listing=False, unsigned_listing=False, legacy_version=False, profile_listing=False, unqualified_listing=False, reference_server=False, s6_audio_home=False, continuous=False):
    if not mirrorlink_ip:
        raise RuntimeError("Car mode requires --mirrorlink-ip (192.168.7.2/24)")
    if adb("shell", "getprop sys.usb.config") != "mtp,adb":
        raise RuntimeError("Restore MTP+ADB first")
    eth = adb("shell", "dumpsys ethernet")
    if "Tethered interface requests: 0" not in eth:
        raise RuntimeError("An Ethernet reservation is already active")
    if any(name != "usb0" for name in re.findall(r"^    ([a-z]+\d+):NetworkInterfaceState", eth, re.M)):
        raise RuntimeError("Other Ethernet interfaces present; refusing reservation")
    if adb("shell", "settings get global adb_wifi_enabled") != "1":
        raise RuntimeError("First explicitly enable Wireless debugging on trusted Wi-Fi; no settings were changed")
    if not re.search(r"\binet \d+\.\d+\.\d+\.\d+/", adb("shell", "ip -4 addr show wlan0")):
        raise RuntimeError("No Wi-Fi IPv4 connection; no settings were changed")
    if "CAR_ACTIVE=true" in helper("AppReservation", "car-status"):
        raise RuntimeError("Car session already armed; stop it before preparing another")
    try:
        created = int(adb("shell", "date +%s")) * 1000
        token = str(uuid.uuid4())
        print(adb("shell", f"am start -f 0x10008000 -n dev.mirrorlink.lab/.MainActivity --ez arm_car true --ez bounded_test {str(not continuous).lower()} --es arm_token {token} --el arm_created_at {created} --ez s6_audio_home {str(s6_audio_home).lower()} --ez reference_server {str(reference_server).lower()} --ez unqualified_listing {str(unqualified_listing).lower()} --ez profile_listing {str(profile_listing).lower()} --ez home_listing {str(home_listing).lower()} --ez unsigned_listing {str(unsigned_listing).lower()} --ez legacy_version {str(legacy_version).lower()}"))
        for _ in range(10):
            state = helper("AppReservation", "car-status")
            if "CAR_ACTIVE=true" in state:
                break
            time.sleep(.5)
        else:
            raise RuntimeError("Unlock the phone and grant app permissions; car foreground session did not arm")
        print(helper("AppReservation", "reserve"))
        mode = "car pre-attach" if pre_attach else "car"
        if mirrorlink_ip: mode += " mirrorlink-ip"
        adb("shell", f"rm -f /data/local/tmp/mirrorlink-ncm.stop; setsid nohup env CLASSPATH={HELPER} app_process /system/bin TetheringProbe {mode} >/data/local/tmp/mirrorlink-ncm.log 2>&1 </dev/null &")
        time.sleep(4)
        ready()
        deadline = time.monotonic() + 12
        while True:
            owner = adb("shell", "cat /data/local/tmp/mirrorlink-ncm.log")
            if "START_RESULT=0" in owner or time.monotonic() >= deadline: break
            time.sleep(.5)
        if "START_RESULT=0" not in owner:
            raise RuntimeError("NCM helper did not confirm start: " + owner)
        print(owner)
        print(helper("AppReservation", "car-status"))
        if pre_attach:
            print("EXPERIMENTAL PRE-ATTACH: unplug USB, wait 12 seconds, then connect to the parked RCD330.")
        else:
            print("ARMED: connect to the parked RCD330 now. Session ends when stopped." if continuous else "ARMED: connect to the parked RCD330 now. Session ends after 3 minutes from arming.")
        print("Keep trusted Wi-Fi and Wireless debugging active. Use app/notification Stop to end early.")
        print("Afterward, turn Wireless debugging off; reconnect to Mac and export logs. Generated display unless fresh Android screen sharing is active.")
    except BaseException:
        stop()
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["arm", "stop", "status", "export"])
    parser.add_argument("--continuous", action="store_true", help="Explicit Stop-controlled car session instead of three-minute test")
    parser.add_argument("--pre-attach", action="store_true", help="Experimental arm mode: allow NCM recovery while USB is unplugged")
    parser.add_argument("--mirrorlink-ip", action="store_true", help="Arm with local-only DHCP addresses 192.168.7.2 and 192.168.7.44")
    parser.add_argument("--home-listing", action="store_true", help="Experimental additional generated lab status UI entry (no capture/audio)")
    parser.add_argument("--legacy-unsigned-list", action="store_true", help="Experimental omission of dummy app-list signature only")
    parser.add_argument("--legacy-version-1-0", action="store_true", help="Omit version extension for implicit legacy1.0; requires unsigned-list mode")
    parser.add_argument("--profile-listing", action="store_true", help="Opt-in explicit supported profile0 in generated app listings")
    parser.add_argument("--unqualified-listing", action="store_true", help="Namespace-free app-list experiment; requires isolated --profile-listing")
    parser.add_argument("--reference-server", action="store_true", help="Adapted legacy VNC/home server mode; generated screens, no RTP/capture")
    parser.add_argument("--s6-audio-home", action="store_true", help="Isolated reference listing experiment: six entries, RTP metadata only, no audio transport")
    args = parser.parse_args()
    if args.s6_audio_home:
        if args.reference_server: parser.error("Use --s6-audio-home alone, not --reference-server")
        args.reference_server = True
    if args.reference_server and (args.action != "arm" or args.home_listing or args.profile_listing or args.unqualified_listing or args.legacy_unsigned_list or args.legacy_version_1_0): parser.error("--reference-server requires arm without other listing flags")
    if args.unqualified_listing and (args.action != "arm" or not args.profile_listing or args.home_listing or args.legacy_unsigned_list or args.legacy_version_1_0): parser.error("--unqualified-listing requires arm --profile-listing without other listing variants")
    if args.profile_listing and args.action != "arm": parser.error("--profile-listing is only valid with arm")
    if args.legacy_version_1_0 and (args.action != "arm" or not args.legacy_unsigned_list or args.home_listing): parser.error("--legacy-version-1-0 requires arm --legacy-unsigned-list without --home-listing")
    if args.legacy_unsigned_list and args.action != "arm": parser.error("--legacy-unsigned-list is only valid with arm")
    if args.home_listing and args.action != "arm": parser.error("--home-listing is only valid with arm")
    if args.mirrorlink_ip and args.action != "arm": parser.error("--mirrorlink-ip is only valid with arm")
    if args.pre_attach and args.action != "arm": parser.error("--pre-attach is only valid with arm")
    if args.continuous and args.action != "arm": parser.error("--continuous is only valid with arm")
    verify()
    if args.action == "arm":
        arm(args.pre_attach, args.mirrorlink_ip, args.home_listing, args.legacy_unsigned_list, args.legacy_version_1_0, args.profile_listing, args.unqualified_listing, args.reference_server, args.s6_audio_home, args.continuous)
    elif args.action == "stop":
        stop()
    elif args.action == "status":
        print(helper("AppReservation", "car-status"))
        print(adb("shell", "getprop sys.usb.config; getprop sys.usb.state; settings get global adb_wifi_enabled"))
    else:
        target = ROOT / "build/car-session-log.txt"
        target.parent.mkdir(exist_ok=True)
        target.write_text(adb("exec-out", "run-as", "dev.mirrorlink.lab", "cat", "files/discovery.log") + "\n\nUSB helper:\n" + adb("shell", "cat /data/local/tmp/mirrorlink-ncm.log", required=False) + "\n")
        for label, service in [("usb", "usb"), ("tethering", "tethering"), ("network-stack", "network_stack")]:
            (ROOT / ("build/car-session-" + label + ".txt")).write_text(adb("shell", "dumpsys", "-t", "3", service, required=False) + "\n")
        print(target)


if __name__ == "__main__":
    try:
        main()
    except RuntimeError as error:
        raise SystemExit(str(error))
