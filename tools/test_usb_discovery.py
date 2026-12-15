#!/usr/bin/env python3
"""Test real USB multicast discovery and SOAP, restoring the rootless session."""
from pathlib import Path
import argparse
import re
import socket
import subprocess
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

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--ml-handshake", action="store_true", help="Exercise RFB3.7 and partial MirrorLink display/event/context negotiation; requires --static-screen")
parser.add_argument("--legacy-version-1-0", action="store_true", help="Verify implicit legacy1.0 descriptor; requires unsigned-list mode")
parser.add_argument("--legacy-unsigned-list", action="store_true", help="Test omission of dummy app-list signature only; requires --static-screen")
parser.add_argument("--reference-server", action="store_true", help="Verify adapted legacy generated-screen server")
parser.add_argument("--unqualified-listing", action="store_true", help="Verify isolated namespace-free signed profile0 listing")
parser.add_argument("--profile-listing", action="store_true", help="Verify isolated explicit profile0 listing; requires --static-screen")
parser.add_argument("--home-listing", action="store_true", help="Verify the opt-in lab status UI entry; requires --static-screen")
parser.add_argument("--static-screen", action="store_true", help="Opt in to generated test pixels and verify SOAP launch plus actual RFB framebuffer over USB")
parser.add_argument("--mirrorlink-ip", action="store_true", help="Request local-only DHCP server 192.168.7.2 and client 192.168.7.44")
parser.add_argument("--default-ncm", action="store_true", help="Explicitly authorized experiment: temporarily set unlocked USB default to NCM, then restore MTP")
parser.add_argument("--pre-attach", action="store_true", help="Experimental: recover NCM even while detached; requires --reconnect and verified wireless --observer")
parser.add_argument("--observer", help="Existing TLS wireless ADB IP:port for passive detached-state observation")
parser.add_argument("--watch-reset", action="store_true", help="Use detached on-phone shell watchdog and inject a software USB reset; not a physical reconnect test")
parser.add_argument("--reconnect", action="store_true", help="After passing discovery, wait for a physical USB unplug/replug and retest without restarting the phone probe")
parser.add_argument("--allow-unicast", action="store_true", help="Diagnostic only: allow a unicast fallback when multicast fails")
parser.add_argument("--s6-audio-home", action="store_true", help="Verify isolated six-entry RTP metadata experiment; no audio transport")
parser.add_argument("--playback-capture", action="store_true", help="Accept and validate captured PCM RTP packets; requires --phone-capture")
parser.add_argument("--phone-capture", action="store_true", help="Verify fresh user-consented phone frames in memory only; requires --s6-audio-home")
options = parser.parse_args()
if options.playback_capture and not options.phone_capture: parser.error("--playback-capture requires --phone-capture")
if options.phone_capture and not options.s6_audio_home: parser.error("--phone-capture requires --s6-audio-home")
if options.s6_audio_home:
    if options.reference_server: parser.error("Use --s6-audio-home without --reference-server")
    options.reference_server = True
if options.reference_server and (not options.static_screen or options.home_listing or options.profile_listing or options.unqualified_listing or options.legacy_unsigned_list or options.legacy_version_1_0): parser.error("--reference-server requires --static-screen and excludes listing flags")
if options.legacy_version_1_0 and not options.legacy_unsigned_list: parser.error("--legacy-version-1-0 requires --legacy-unsigned-list")
if options.legacy_unsigned_list and (not options.static_screen or options.home_listing): parser.error("--legacy-unsigned-list requires --static-screen and is isolated from --home-listing")
if options.unqualified_listing and not options.profile_listing: parser.error("--unqualified-listing requires --profile-listing")
if options.profile_listing and (not options.static_screen or options.home_listing or options.legacy_unsigned_list or options.legacy_version_1_0): parser.error("--profile-listing requires --static-screen and excludes other listing variants")
if options.home_listing and not options.static_screen: parser.error("--home-listing requires --static-screen")
if options.ml_handshake and not options.static_screen: parser.error("--ml-handshake requires --static-screen")
if options.reference_server:
    options.home_listing = True; options.profile_listing = True
    options.legacy_unsigned_list = True; options.legacy_version_1_0 = True
multicast_passed = False
observer = None
if options.pre_attach and (not options.reconnect or not options.observer):
    parser.error("--pre-attach requires --reconnect and --observer")
verify()
if adb("shell", "settings get global adb_wifi_enabled").strip() != "1":
    raise SystemExit("Guarded USB validation needs explicitly approved Wireless debugging on trusted Wi-Fi; no setting was changed")
if options.default_ncm:
    if not options.pre_attach: parser.error("--default-ncm requires --pre-attach and its verified observer")
    if "screen_unlocked_functions=MTP" not in adb("shell", "dumpsys usb"):
        raise SystemExit("Original USB default must be MTP")
if options.pre_attach:
    import ipaddress
    host, port = options.observer.rsplit(":", 1)
    if not ipaddress.ip_address(host).is_private or not 1 <= int(port) <= 65535:
        parser.error("Private observer IP:port required")
    observer = ["adb", "-s", options.observer]
    for prop, expected in [("ro.serialno", CONFIG["serial"]), ("ro.product.device", CONFIG["device"])]:
        actual = subprocess.check_output(observer + ["shell", "getprop", prop], text=True, timeout=5).strip()
        if actual != expected: raise SystemExit("Wireless observer is not the primary Motorola")
if (options.watch_reset or options.pre_attach) and adb("shell", "settings get global adb_wifi_enabled").strip() != "1":
    raise SystemExit("Watch recovery requires user-approved Wireless debugging and a trusted Wi-Fi connection; this runner does not enable them")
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
    launcher = "setsid nohup"
    mode = "watch pre-attach" if options.pre_attach else ("watch" if options.watch_reset or options.reconnect else "probe")
    if options.default_ncm: mode += " default-ncm"
    if options.mirrorlink_ip: mode += " mirrorlink-ip"
    adb("shell", f"rm -f /data/local/tmp/mirrorlink-ncm.stop; {launcher} env CLASSPATH={helper} app_process /system/bin TetheringProbe {mode} >/data/local/tmp/mirrorlink-ncm.log 2>&1 </dev/null &")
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
    helper_report = adb("shell", "cat /data/local/tmp/mirrorlink-ncm.log")
    owner = re.search(r"OWNER_PID=(\d+) WATCH=", helper_report)
    if not owner or "HELPER_END reason=" in helper_report:
        raise RuntimeError("Background local-only guard did not become ready")
    adb("shell", "kill -0 " + owner.group(1))
    log.append("USB_GUARD_READY_PASS owner=" + owner.group(1)); print(log[-1], flush=True)
    ports = subprocess.check_output(["/usr/sbin/networksetup", "-listallhardwareports"], text=True)
    blocks = [b for b in ports.split("\n\n") if ("Hardware Port: " + CONFIG["model"]).lower() in b.lower()]
    if len(blocks) != 1: raise RuntimeError("Cannot identify Motorola USB Ethernet interface")
    interface = re.search(r"^Device: (en\d+)$", blocks[0], re.M).group(1)
    host = None
    for _ in range(12):
        text = subprocess.check_output(["/sbin/ifconfig", interface], text=True)
        m = re.search(r"\binet (192\.168\.7\.44)" if options.mirrorlink_ip else r"\binet (10\.[0-9.]+)", text)
        if m: host = m.group(1); break
        time.sleep(1)
    if host is None: raise RuntimeError("No private IPv4 DHCP lease on Mac")
    import urllib.request
    import xml.etree.ElementTree as ET
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    run("TetheringProbe", "snapshot")
    started = run("AppReservation", "start-s6-probe" if options.s6_audio_home else "start-reference-probe" if options.reference_server else "start-unqualified-probe" if options.unqualified_listing else "start-profile-probe" if options.profile_listing else "start-legacy-version-probe" if options.legacy_version_1_0 else "start-unsigned-probe" if options.legacy_unsigned_list else "start-home-probe" if options.home_listing else "start-screen-probe" if options.static_screen else "start-probe")
    location = re.search(r"LOCATION=(http://\S+)", started).group(1)
    phone = location.split("/")[2].split(":")[0]
    if options.mirrorlink_ip and phone != "192.168.7.2": raise RuntimeError("Requested MirrorLink server IPv4 was not applied")
    for diagnostic in [["/sbin/ifconfig", interface], ["/sbin/route", "-n", "get", "-ifscope", interface, "239.255.255.250"]]:
        result = subprocess.run(diagnostic, capture_output=True, text=True)
        print(result.stdout + result.stderr, flush=True)
        log.append(result.stdout + result.stderr)
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP) as discovery:
        discovery.setsockopt(socket.IPPROTO_IP, 25, socket.if_nametoindex(interface)) # macOS IP_BOUND_IF
        discovery.bind((host, 0)); discovery.settimeout(6)
        discovery.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(host))
        request = ('M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: "ssdp:discover"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:TmServerDevice:1\r\n\r\n')
        try:
            discovery.sendto(request.encode(), ("239.255.255.250", 1900))
            response, peer = discovery.recvfrom(8192)
            response = response.decode()
            if peer[0] != phone or not response.startswith("HTTP/1.1 200 OK\r\n") or location not in response or "ST: urn:schemas-upnp-org:device:TmServerDevice:1\r\n" not in response or "USN: uuid:" not in response:
                raise RuntimeError("Invalid USB SSDP response: " + response)
            multicast_passed = True
            log.append("USB_MULTICAST_SSDP_PASS " + response)
        except OSError as error:
            log.append("USB_MULTICAST_SSDP_BLOCKED " + str(error))
            discovery.sendto(request.encode(), (phone, 1900))
            response, peer = discovery.recvfrom(8192)
            if peer[0] != phone or location.encode() not in response:
                raise RuntimeError("Invalid unicast SSDP response")
            log.append("USB_UNICAST_SSDP_PASS " + response.decode())
        print(log[-1], flush=True)
    def fetch(url, body=None, action=None):
        headers = {} if action is None else {"Content-Type": 'text/xml; charset="utf-8"', "SOAPAction": '"' + action + '"'}
        with opener.open(urllib.request.Request(url, data=body, headers=headers), timeout=5) as result:
            data = result.read()
            if action is not None:
                if result.headers.get_all("EXT") != [""]: raise RuntimeError("SOAP response needs exactly one empty EXT header")
                servers = result.headers.get_all("SERVER")
                if not servers or len(servers) != 1 or not re.fullmatch(r"[A-Za-z0-9._-]{1,32}/[A-Za-z0-9._-]{1,64} UPnP/1[.]0 MirrorLinkLab/0[.]2", servers[0]): raise RuntimeError("SOAP response server identity mismatch")
                if result.headers.get_content_type() != "text/xml" or result.headers.get_content_charset() != "utf-8": raise RuntimeError("SOAP response charset mismatch")
                if result.headers.get_all("Content-Length") != [str(len(data))]: raise RuntimeError("SOAP response byte length mismatch")
                marker = "USB_SOAP_HEADERS_PASS action=" + action.rsplit("#",1)[-1] + " ext=empty server=prototype utf8=true length=true"
                log.append(marker); print(marker, flush=True)
            ET.fromstring(data); return data.decode()
    description = fetch(location)
    if options.legacy_version_1_0 and "X_mirrorLinkVersion" in description: raise RuntimeError("Legacy descriptor still advertises explicit version")
    if options.legacy_version_1_0: print("USB_IMPLICIT_LEGACY_VERSION_PASS", flush=True)
    if "TmServerDevice:1" not in description: raise RuntimeError("Wrong device description")
    base = location.rsplit("/", 1)[0]
    for service in ["TmClientProfile", "TmApplicationServer"]:
        fetch(base + "/" + service + "/scpd.xml")
    for service, action, arguments, expected in [
        ("TmClientProfile", "GetMaxNumProfiles", "", "GetMaxNumProfilesResponse"),
        ("TmApplicationServer", "GetApplicationList", "<AppListingFilter></AppListingFilter><ProfileID>0</ProfileID>", "appList")]:
        urn = "urn:schemas-upnp-org:service:" + service + ":1"
        body = ('<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:' + action + ' xmlns:u="' + urn + '">' + arguments + '</u:' + action + '></s:Body></s:Envelope>').encode()
        answer = fetch(base + "/" + service + "/control", body, urn + "#" + action)
        if expected not in answer: raise RuntimeError("Unexpected SOAP response: " + answer)
        log.append("USB_SOAP_PASS " + action + " " + answer); print(log[-1], flush=True)
        chunked_answer = fetch(base + "/" + service + "/control", [body[:17], body[17:]], urn + "#" + action)
        if expected not in chunked_answer: raise RuntimeError("Unexpected chunked SOAP reply")
        log.append("USB_CHUNKED_SOAP_PASS " + action); print(log[-1], flush=True)
    from xml.sax.saxutils import escape
    profile_urn = "urn:schemas-upnp-org:service:TmClientProfile:1"
    def profile_action(action, profile=None):
        arguments = "<ProfileID>0</ProfileID>"
        if profile is not None:
            arguments += "<ClientProfile>" + escape(profile) + "</ClientProfile>"
        body = ('<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:' + action
                + ' xmlns:u="' + profile_urn + '">' + arguments + '</u:' + action + '></s:Body></s:Envelope>').encode()
        # Also exercise profile updates with chunked framing, as used by Harman.
        result = ET.fromstring(fetch(base + "/TmClientProfile/control", [body[:17], body[17:]], profile_urn + "#" + action))
        return result.find(".//" + ("ResultProfile" if action == "SetClientProfile" else "ClientProfile")).text
    profile_action("SetClientProfile", "<clientProfile><clientID>usb-regression</clientID><iconPreference><width>800</width><height>480</height></iconPreference></clientProfile>")
    profile_action("SetClientProfile", "<clientProfile><iconPreference><width>640</width></iconPreference></clientProfile>")
    merged = ET.fromstring(profile_action("GetClientProfile"))
    if (merged.findtext("clientID"), merged.findtext("iconPreference/width"), merged.findtext("iconPreference/height")) != ("usb-regression", "640", "480"):
        raise RuntimeError("Partial profile update lost stored settings")
    if profile_action("SetClientProfile", "") != "<clientProfile/>":
        raise RuntimeError("Profile reset failed")
    log.append("USB_PROFILE_MERGE_PASS chunked=true nested=true retained=true get=true reset=true")
    print(log[-1], flush=True)
    normalized = profile_action("SetClientProfile", "<clientProfile><rtpStreaming><audioIPL>7</audioIPL><audioMPL>9</audioMPL></rtpStreaming></clientProfile>")
    audio = ET.fromstring(normalized)
    if (audio.findtext("rtpStreaming/audioIPL"), audio.findtext("rtpStreaming/audioMPL")) != ("4800", "9600"):
        raise RuntimeError("Unsupported audio defaults not negotiated")
    if profile_action("GetClientProfile") != normalized: raise RuntimeError("Audio Result/Get mismatch")
    if profile_action("SetClientProfile", "") != "<clientProfile/>": raise RuntimeError("Audio check reset failed")
    log.append("USB_PROFILE_AUDIO_DEFAULTS_PASS chunked=true result=true get=true reset=true")
    print(log[-1], flush=True)
    if options.static_screen:
        from urllib.parse import urlsplit
        import struct
        urn = "urn:schemas-upnp-org:service:TmApplicationServer:1"
        def app_action(action, args):
            body = ('<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:' + action
                    + ' xmlns:u="' + urn + '">' + args + '</u:' + action + '></s:Body></s:Envelope>').encode()
            return ET.fromstring(fetch(base + "/TmApplicationServer/control", body, urn + "#" + action))
        for certification_filter in ("", "*"):
            certified = app_action("GetCertifiedApplicationsList", "<AppCertFilter>" + certification_filter + "</AppCertFilter><ProfileID>0</ProfileID>")
            certified_ids = certified.find(".//CertifiedAppList")
            if certified_ids is None or (certified_ids.text or "") != "": raise RuntimeError("Lab apps must not be reported certified")
        print("USB_CERTIFIED_LIST_PASS empty=true wildcard=true certifiedCount=0", flush=True)
        from eventing_check import verify_events
        verify_events(base, host, phone, opener, app_action, "0x1,0x2,0x5,0x6,0x7,0x8" if options.s6_audio_home else "0x1,0x2" if options.home_listing else "0x1")
        log.append("USB_GENA_PASS initial=true sequence=true renew=true launch=true terminate=true unsubscribe=true"); print(log[-1], flush=True)
        listing = app_action("GetApplicationList", "<ProfileID>0</ProfileID><AppListingFilter>protocolId=&quot;VNC&quot;</AppListingFilter>")
        listing_xml = listing.find(".//AppListing").text
        (root / "build/usb-received-app-list.xml").write_text(listing_xml)
        apps = ET.fromstring(listing_xml)
        if options.legacy_unsigned_list and apps.find("{http://www.w3.org/2000/09/xmldsig#}Signature") is not None: raise RuntimeError("Unsigned experiment still exposes signature")
        if options.legacy_unsigned_list: print("USB_LEGACY_UNSIGNED_LIST_PASS", flush=True)
        ns = "" if options.unqualified_listing or options.reference_server else "{urn:schemas-upnp-org:tmapplicationserver:applist-1-0}"
        if options.profile_listing and not options.s6_audio_home:
            entries = apps.findall(ns + "app")
            if [entry.findtext(ns + "appID") for entry in entries] != (["0x1","0x2"] if options.reference_server else ["0x1"]): raise RuntimeError("Profile experiment entry mismatch")
            if any(len(entry.findall(ns + "allowedProfileIDs")) != 1 or entry.findtext(ns + "allowedProfileIDs") != "0" for entry in entries): raise RuntimeError("Explicit profile0 missing or incorrect")
            import json, re
            fixture = (root / ("app/src/main/java/dev/mirrorlink/lab/ReferenceAppList.java" if options.reference_server else "app/src/main/java/dev/mirrorlink/lab/UnqualifiedAppList.java" if options.unqualified_listing else "app/src/main/java/dev/mirrorlink/lab/ProfileAppList.java")).read_text()
            expected = json.loads(re.search((r'BOTH' if options.reference_server else r'XML' if options.unqualified_listing else r'SERVER') + r'\s*=\s*("(?:[^"\\]|\\.)*")\s*;', fixture).group(1))
            if listing_xml != expected: raise RuntimeError("Received profile listing differs from independently verified signed fixture")
            if options.unqualified_listing:
                if apps.tag != "appList" or any(element.tag.startswith("{urn:schemas-upnp-org:tmapplicationserver:applist-1-0}") for element in apps.iter()): raise RuntimeError("App list still qualified")
                print("USB_UNQUALIFIED_LISTING_PASS exactSignedFixture=true namespace=none profile=0", flush=True)
            print("USB_REFERENCE_LISTING_PASS exactFixture=true legacy=true home=true audio=false" if options.reference_server else "USB_PROFILE_LISTING_PASS exactSignedFixture=true profile=0", flush=True)
        if options.s6_audio_home:
            import json,re
            fixture=(root / "app/src/main/java/dev/mirrorlink/lab/S6AudioHomeList.java").read_text()
            expected=ET.fromstring(json.loads(re.search(r'XML\s*=\s*("(?:[^"\\]|\\.)*")\s*;',fixture).group(1)))
            full=ET.fromstring(app_action("GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter/>").find(".//AppListing").text)
            if ET.tostring(full)!=ET.tostring(expected): raise RuntimeError("S6/optional bridge fixture mismatch")
            (root / "build/usb-received-s6-app-list.xml").write_bytes(ET.tostring(full))
            rtp=ET.fromstring(app_action("GetApplicationList",'<ProfileID>0</ProfileID><AppListingFilter>protocolID=&quot;RTP&quot;</AppListingFilter>').find(".//AppListing").text)
            if [a.findtext("appID") for a in rtp.findall("app")] != ["0x00000005","0x00000006","0x00000007","0x00000008"]: raise RuntimeError("RTP filter mismatch")
            expected_vnc=[a for a in expected.findall("app") if a.findtext("remotingInfo/protocolID")=="VNC"]
            if [ET.tostring(a) for a in apps.findall("app")] != [ET.tostring(a) for a in expected_vnc]: raise RuntimeError("S6 VNC filtered fixture mismatch")
            from urllib.parse import urlparse
            for audio_id,payload in [(5,99),(6,98)]:
                uri=urlparse(app_action("LaunchApplication",f"<AppID>0x{audio_id}</AppID><ProfileID>0</ProfileID>").find(".//AppURI").text)
                if uri.scheme.lower()!="rtp" or uri.hostname!=phone or not uri.port: raise RuntimeError("Invalid real RTP URI")
                with socket.socket(socket.AF_INET,socket.SOCK_DGRAM) as udp:
                    udp.bind((host,0));udp.settimeout(2);udp.sendto(b"x",(phone,uri.port));packet,peer=udp.recvfrom(2048)
                    idle=len(packet)==12 and packet[0]==128 and packet[1]==(128|payload)
                    media=(options.playback_capture and len(packet)==24+(960 if payload==99 else 480)
                           and packet[0]==144 and packet[1]==payload and packet[12:16]==bytes.fromhex("388c0002")
                           and packet[16:24]==bytes(8))
                    if peer!=(phone,uri.port) or not (idle or media): raise RuntimeError("RTP packet framing/payload mismatch")
                    print("USB_RTP_PACKET_PASS payload="+str(payload)+" kind="+("idle" if idle else "captured-pcm")+" bytes="+str(len(packet)),flush=True)
                    status=app_action("GetApplicationStatus",f"<AppID>0x{audio_id}</AppID>")
                    if "Foreground" not in "".join(status.itertext()): raise RuntimeError("RTP lifecycle state missing")
                    app_action("TerminateApplication",f"<AppID>0x{audio_id}</AppID><ProfileID>0</ProfileID>")
            print("USB_RTP_PASS payload99=true payload98=true UDP=true terminate=true playbackAllowed="+str(options.playback_capture),flush=True)
            print("USB_S6_LISTING_PASS baseSixEntries=true upstreamFields=true certified=false",flush=True)
        icon = apps.find(".//" + ns + "icon")
        if icon is None or [icon.findtext(ns + key) for key in ["mimetype", "width", "height", "depth"]] != ["image/png", "128", "128", "24"]:
            raise RuntimeError("Missing/default icon metadata mismatch")
        icon_path = icon.findtext(ns + "url")
        if icon_path != "/icons/static-test-v1.png": raise RuntimeError("Unexpected icon URL")
        with opener.open(base + icon_path, timeout=5) as result:
            icon_data = result.read()
            if result.headers.get_content_type() != "image/png" or int(result.headers["Content-Length"]) != len(icon_data):
                raise RuntimeError("Icon HTTP MIME/length mismatch")
        if icon_data[:8] != b"\x89PNG\r\n\x1a\n" or struct.unpack(">IIBB", icon_data[16:26]) != (128,128,8,2):
            raise RuntimeError("Icon is not RGB24 128x128 PNG")
        import zlib
        offset = 8
        while offset < len(icon_data):
            size = struct.unpack(">I", icon_data[offset:offset+4])[0]
            chunk = icon_data[offset+4:offset+8+size]
            if len(chunk) != size+4 or zlib.crc32(chunk) & 0xffffffff != struct.unpack(">I", icon_data[offset+8+size:offset+12+size])[0]:
                raise RuntimeError("PNG chunk integrity failure")
            offset += size+12
        if offset != len(icon_data): raise RuntimeError("PNG framing mismatch")
        (root / "build/usb-received-static-icon.png").write_bytes(icon_data)
        log.append("USB_APP_ICON_PASS png=true width=128 height=128 depth=24 crc=true"); print(log[-1], flush=True)
        app_id = "0x2" if options.home_listing else apps.find(".//" + ns + "appID").text
        if options.home_listing and [int(a.findtext(ns+"appID"),16) for a in apps.findall(ns+"app")] != [1,2]: raise RuntimeError("Home/server listing mismatch")
        launch = app_action("LaunchApplication", "<ProfileID>0</ProfileID><AppID>" + app_id + "</AppID>")
        uri = urlsplit(launch.find(".//AppURI").text)
        if uri.scheme.lower() != "vnc" or uri.hostname != phone or not uri.port:
            raise RuntimeError("Unexpected display endpoint")
        def exact(sock, size):
            data = bytearray()
            while len(data) < size:
                part = sock.recv(size - len(data))
                if not part: raise RuntimeError("Early RFB EOF")
                data.extend(part)
            return bytes(data)
        with socket.create_connection((phone, uri.port), timeout=5) as display:
            if exact(display, 12) != b"RFB 003.008\n": raise RuntimeError("RFB version")
            display.sendall(b"RFB 003.007\n" if options.ml_handshake else b"RFB 003.008\n")
            if exact(display, 2) != b"\x01\x01": raise RuntimeError("RFB security types")
            display.sendall(b"\x01")
            if not options.ml_handshake and exact(display, 4) != b"\0" * 4: raise RuntimeError("RFB security result")
            display.sendall(b"\x01")
            init = exact(display, 24)
            width, height = struct.unpack(">HH", init[:4])
            name = exact(display, struct.unpack(">I", init[20:24])[0])
            if (width, height) != (800, 480) or (b"PHONE DISPLAY (view only)" if options.phone_capture else b"STATIC TEST ONLY") not in name: raise RuntimeError("Wrong framebuffer")
            if options.ml_handshake:
                display.sendall(struct.pack(">BBHii", 2, 0, 2, -523, -524))
                if exact(display, 4) != bytes([128,1,0,12]): raise RuntimeError("Missing server display config")
                config = exact(display, 12)
                if config != bytes([1,0 if options.reference_server else 3,0,0,0,1,0,1,0,1,0,1]): raise RuntimeError("Incorrect display support")
                payload = struct.pack(">BBHHHHHHII", 1,0,0,800,480,0,0,0,0x10001,0)
                if options.reference_server: payload = payload[:14]
                display.sendall(struct.pack(">BBH", 128,2,len(payload)) + payload)
                if exact(display, 4) != bytes([128,3,0,28]): raise RuntimeError("Missing server events")
                events = exact(display, 28)
                if any(events[8:]): raise RuntimeError("Unexpected input capabilities")
                display.sendall(bytes([128,4,0,28]) + bytes(28))
                if options.reference_server:
                    display.sendall(bytes([128,12,0,4,0,3,0,0]))
                    if exact(display,8) != bytes([128,11,0,4,0,0,0,0]): raise RuntimeError("Reference status must remain unknown")
                    print("USB_REFERENCE_STATUS_PASS unknown=true", flush=True)
                display.sendall(bytes([128,250,0,3,1,2,3])) # Future extension must not desynchronize
            else:
                display.sendall(struct.pack(">BBHi", 2, 0, 1, 16)) # Raw fallback
            if options.phone_capture:
                print("USB_PHONE_IDLE_RESUME_CHECK waitingSeconds=11",flush=True)
                time.sleep(11) # Deliberately exceed the server's between-message read timeout.
            display.sendall(struct.pack(">BBHHHH", 3, 0, 0, 0, width, height))
            if options.ml_handshake:
                if exact(display, 4) != bytes([0,0,0,2]): raise RuntimeError("Missing context rectangle")
                context = exact(display, 32)
                if struct.unpack(">HHHHiIHHIII", context) != (0,0,800,480,-524,0 if options.phone_capture else 2 if options.home_listing else 1,0,0,0 if options.phone_capture else 0x00010001 if options.home_listing else 0xF0000001,0,0):
                    raise RuntimeError("Wrong context or trust claim")
                update = bytes([0,0,0,1]) + exact(display,12)
            else:
                update = exact(display, 16)
            if struct.unpack(">BBHHHHHi", update) != (0, 0, 1, 0, 0, width, height, 0): raise RuntimeError("Wrong rectangle")
            pixels = exact(display, width * height * 4)
            if not options.home_listing and pixels[720 * 4:720 * 4 + 4] != b"\xff\xff\xff\0": raise RuntimeError("Wrong generated pixels")
            if options.ml_handshake:
                display.sendall(bytes([128,0,0,0]))
                if exact(display,4) != bytes([128,0,0,0]) or display.recv(1): raise RuntimeError("ByeBye failed")
                log.append("USB_ML_HANDSHAKE_PASS rfb=3.7 display=true events=true context=untrusted unknownExtension=ignored byeBye=true")
                print(log[-1], flush=True)
            if options.phone_capture:
                print("USB_PHONE_CAPTURE_PASS framebufferBytes="+str(len(pixels))+" context=unknown persisted=false",flush=True)
                del pixels
                pixels = b"" # Never persist user-captured image bytes.
            else:
                # Save only generated pixels: no phone screen data is captured.
                rgb = bytearray()
                for offset in range(0, len(pixels), 4): rgb.extend(pixels[offset:offset+3][::-1])
                if options.home_listing:
                    from PIL import Image
                    expected = Image.open(root / "build/lab-status-screen.png").convert("RGB").tobytes()
                    if bytes(rgb) != expected: raise RuntimeError("Full USB lab status image differs from source artifact")
                    log.append("USB_HOME_UI_PASS fullImage=true appID=0x2"); print(log[-1], flush=True)
                (root / "build/static-test-screen.ppm").write_bytes(f"P6\n{width} {height}\n255\n".encode() + rgb)
        if options.reference_server and options.ml_handshake: print("USB_SHORT_DISPLAY_PASS bytes=14 framebuffer=true", flush=True)
        log.append(("USB_PHONE_FRAMEBUFFER_PASS" if options.phone_capture else "USB_STATIC_RFB_PASS") + " launch=true handshake=true framebuffer=800x480 bytes=" + str(width*height*4))
        print(log[-1], flush=True)
    log.append("USB_HTTP_DESCRIPTION_AND_SCPD_PASS"); print(log[-1], flush=True)
    if not multicast_passed and not options.allow_unicast:
        raise RuntimeError("Multicast discovery did not pass. Check macOS Local Network permission for the hosting app; use --allow-unicast only for partial diagnostics.")
    log.append("USB_DISCOVERY_SUITE_PASS" if multicast_passed else "USB_DISCOVERY_PARTIAL_UNICAST_ONLY")
    print(log[-1], flush=True)

    if options.watch_reset:
        print("SOFTWARE_USB_RESET_REQUESTED", flush=True)
        adb("shell", "svc usb setFunctions mtp", required=False)
        time.sleep(9); ready()
        after = run("AppReservation", "diagnose")
        watcher = adb("shell", "cat /data/local/tmp/mirrorlink-ncm.log")
        if "RECOVERY_RESULT=0" not in watcher or "BIND_OK " + phone not in after:
            raise RuntimeError("On-phone watchdog did not restore NCM after software reset")
        if f"PID={pid}" not in after: raise RuntimeError("Callback owner process changed")
        fetch(location)
        log.append("USB_SOFTWARE_RESET_RECOVERY_PASS noHostRecoveryCommand=true http=true")
        print(log[-1], flush=True)
    if options.reconnect:
        print("RECONNECT_READY: unplug phone from Mac for 12 seconds, then reconnect to the same Mac port within 60 seconds", flush=True)
        def connected():
            result = subprocess.run(ADB + ["get-state"], capture_output=True, text=True, timeout=3)
            return result.stdout.strip() == "device"
        deadline = time.monotonic() + 30
        while connected():
            if time.monotonic() > deadline: raise RuntimeError("Physical disconnect not observed; reconnect test incomplete")
            time.sleep(.3)
        log.append("USB_PHYSICAL_DISCONNECT_OBSERVED"); print(log[-1], flush=True)
        detached_ncm = False
        detached_events = set()
        if options.pre_attach:
            for _ in range(10):
                if connected(): break
                result = subprocess.run(observer + ["shell", "getprop sys.usb.config; getprop sys.usb.state; dumpsys usb"], capture_output=True, text=True, timeout=6)
                text = result.stdout
                if result.returncode == 0 and text.startswith("ncm,adb\nncm,adb") and re.search(r"(?m)^\s*connected=false\s*$", text):
                    checkpoint = subprocess.check_output(observer + ["shell", "dumpsys tethering"], text=True, timeout=6)
                    still_detached = subprocess.check_output(observer + ["shell", "dumpsys usb"], text=True, timeout=6)
                    if not re.search(r"(?m)^\s*connected=false\s*$", still_detached): break
                    detached_events = {x for x in checkpoint.splitlines() if "USB bcast connected:" in x}
                    detached_ncm = True
                    log.append("USB_DETACHED_NCM_READY config=ncm,adb state=ncm,adb connected=false")
                    print(log[-1], flush=True); break
                time.sleep(.5)
        deadline = time.monotonic() + 60
        while not connected():
            if time.monotonic() > deadline: raise RuntimeError("Phone did not reconnect within bounded test window")
            time.sleep(.3)
        log.append("USB_ADB_RECONNECTED"); print(log[-1], flush=True)
        verify()
        # ADB may return before the NCM network; give it a bounded recovery window.
        deadline = time.monotonic() + 15
        while True:
            after = run("AppReservation", "diagnose", required=False)
            if "BIND_OK " + phone in after or time.monotonic() > deadline: break
            time.sleep(1)
        adb("shell", "getprop sys.usb.config; getprop sys.usb.state; ip -brief addr show usb0", required=False)
        tethering_after = adb("shell", "dumpsys", "tethering")
        if "Upstream wanted: false" not in tethering_after:
            raise RuntimeError("Unexpected upstream request after reconnect")
        if f"PID={pid}" not in after: raise RuntimeError("App callback process changed on reconnect")
        after_ethernet = adb("shell", "dumpsys", "ethernet")
        if "Tethered interface requests: 1" not in after_ethernet:
            raise RuntimeError("Ethernet reservation lost on physical reconnect")
        if "BIND_OK " + phone not in after:
            raise RuntimeError("Original USB IPv4 unavailable after reconnect")
        for _ in range(12):
            result = subprocess.run(["/sbin/ifconfig", interface], capture_output=True, text=True)
            match = re.search(r"\binet (192\.168\.7\.44)" if options.mirrorlink_ip else r"\binet (10\.[0-9.]+)", result.stdout)
            if match: host = match.group(1); break
            time.sleep(.5)
        else: raise RuntimeError("Mac USB lease unavailable after reconnect")
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP) as search:
            search.setsockopt(socket.IPPROTO_IP, 25, socket.if_nametoindex(interface))
            search.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(host))
            search.bind((host, 0)); search.settimeout(5)
            search.sendto(request.encode(), ("239.255.255.250", 1900))
            response, peer = search.recvfrom(8192)
            if peer[0] != phone or location.encode() not in response or not response.startswith(b"HTTP/1.1 200 OK"):
                raise RuntimeError("Existing probe did not respond correctly after reconnect")
        fetch(location)
        if options.pre_attach and not detached_ncm:
            raise RuntimeError("NCM was not verified while physically detached; no pre-attachment success claim")
        if options.default_ncm:
            history = adb("shell", "dumpsys tethering")
            (root / "build/default-ncm-tethering-history.txt").write_text(history)
            events = [x for x in history.splitlines() if "USB bcast connected:" in x]
            attachments = [x for x in events if x not in detached_events and "connected:true configured:true" in x]
            if not attachments or "ncm:true" not in attachments[0]:
                raise RuntimeError("First configured USB event was not verified as NCM")
            log.append("USB_FIRST_CONFIGURED_NCM_PASS " + attachments[0].strip()); print(log[-1], flush=True)
        log.append("USB_PHYSICAL_RECONNECT_PASS sameAppPid=true reservationPreserved=true multicast=true http=true noProbeRestart=true")
        print(log[-1], flush=True)

finally:
    ready()
    adb("shell", "touch /data/local/tmp/mirrorlink-ncm.stop", required=False)
    helper_log = ""
    for _ in range(16):
        helper_log = subprocess.run(ADB + ["shell", "cat /data/local/tmp/mirrorlink-ncm.log"], capture_output=True, text=True, timeout=5).stdout
        if "HELPER_END reason=" in helper_log and "STOP_RESULT=" in helper_log: break
        time.sleep(.5)
    helper_exit_verified = "HELPER_END reason=" in helper_log and "STOP_RESULT=" in helper_log
    print(helper_log, flush=True); log.append(helper_log)
    run("AppReservation", "stop-probe", required=False)
    run("TetheringProbe", "stop", required=False); ready()
    run("AppReservation", "release", required=False)
    adb("shell", "svc", "usb", "setFunctions", "mtp", required=False); ready()
    if options.default_ncm:
        adb("shell", "svc usb setScreenUnlockedFunctions mtp", required=False); ready()
        default = adb("shell", "dumpsys usb")
        if "screen_unlocked_functions=MTP" not in default: raise RuntimeError("USB default restoration not verified")
        log.append("USB_DEFAULT_RESTORE_PASS screen_unlocked_functions=MTP")
    usb = adb("shell", "getprop sys.usb.config; getprop sys.usb.state")
    restored = adb("shell", "dumpsys", "ethernet")
    (root / "build/usb-discovery.txt").write_text("\n\n".join(log) + "\n")
    if usb.strip().splitlines() != ["mtp,adb", "mtp,adb"] or "Tethered interface requests: 0" not in restored:
        raise RuntimeError("USB/reservation cleanup verification failed")

    if not helper_exit_verified:
        raise RuntimeError("USB restored but background helper exit was not verified")
