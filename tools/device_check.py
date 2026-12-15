#!/usr/bin/env python3
"""Check the running phone probe over a temporary ADB HTTP forward.

Optional --address checks real SSDP over the local LAN as well.
"""
import argparse
import socket
import subprocess
import urllib.request
import urllib.error
import xml.etree.ElementTree as ET
from device import ADB, verify

parser = argparse.ArgumentParser()
parser.add_argument("--address", help="Phone IPv4 address for the optional UDP check")
args = parser.parse_args()
verify()
APP = "urn:schemas-upnp-org:service:TmApplicationServer:1"
DEVICE = "urn:schemas-upnp-org:device:TmServerDevice:1"
local = subprocess.check_output(ADB + ["forward", "tcp:0", "tcp:49152"], text=True).strip()
base = f"http://127.0.0.1:{local}"
try:
    with urllib.request.urlopen(base + "/tmserverdevice.xml", timeout=5) as response:
        doc = ET.fromstring(response.read())
    ns = {"d": "urn:schemas-upnp-org:device-1-0"}
    assert doc.findtext("d:device/d:deviceType", namespaces=ns) == DEVICE
    for path in ["TmClientProfile", "TmApplicationServer"]:
        with urllib.request.urlopen(base + f"/{path}/scpd.xml", timeout=5) as response:
            ET.fromstring(response.read())
    body = f'<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:GetApplicationList xmlns:u="{APP}"><AppListingFilter>*</AppListingFilter><ProfileID>0</ProfileID></u:GetApplicationList></s:Body></s:Envelope>'
    request = urllib.request.Request(base + "/TmApplicationServer/control", data=body.encode(), headers={"SOAPAction": f'"{APP}#GetApplicationList"', "Content-Type": "text/xml"})
    with urllib.request.urlopen(request, timeout=5) as response:
        soap = ET.fromstring(response.read())
    listing = next(n for n in soap.iter() if n.tag == "AppListing").text
    assert ET.fromstring(listing).tag == "appList" and len(ET.fromstring(listing)) == 0
    print("PASS on phone: description, service descriptions, SOAP and empty app list (ADB HTTP forward)")
    search = f'M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: "ssdp:discover"\r\nMX: 1\r\nST: {DEVICE}\r\n\r\n'
    udp = subprocess.run(ADB + ["shell", "toybox", "nc", "-u", "-W", "3", "-q", "2", "127.0.0.1", "1900"], input=search.encode(), stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=8)
    assert udp.stdout.startswith(b"HTTP/1.1 200 OK") and DEVICE.encode() in udp.stdout, udp.stderr.decode()
    print("PASS on phone: local UDP discovery request/reply (not a LAN or head-unit test)")
    if args.address:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.settimeout(5)
            sock.sendto(search.encode(), (args.address, 1900))
            reply, peer = sock.recvfrom(8192)
            assert peer[0] == args.address and reply.startswith(b"HTTP/1.1 200 OK") and DEVICE.encode() in reply
            print("PASS on phone: real LAN UDP discovery reply")
finally:
    subprocess.run(ADB + ["forward", "--remove", f"tcp:{local}"], check=True)
