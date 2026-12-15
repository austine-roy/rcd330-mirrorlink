#!/usr/bin/env python3
"""Build honest legacy reference-mode VNC/home listings; no RTP/trust additions."""
from pathlib import Path
import json,re
from lxml import etree as ET
ROOT=Path(__file__).resolve().parents[1];SRC=ROOT/'app/src/main/java/dev/mirrorlink/lab'
NS='urn:schemas-upnp-org:tmapplicationserver:applist-1-0';DS='http://www.w3.org/2000/09/xmldsig#'
def fixture(label):
 return json.loads(re.search(r'\b'+label+r'\s*=\s*("(?:[^"\\]|\\.)*")\s*;',(SRC/'ProfileAppList.java').read_text()).group(1))
def convert(node):
 if not isinstance(node.tag,str) or ET.QName(node).namespace!=NS:raise ValueError('Unexpected app namespace')
 result=ET.Element(ET.QName(node).localname);result.text=node.text;result.tail=node.tail
 for k,v in node.attrib.items():result.set(k,v)
 for child in node:result.append(convert(child))
 return result
# ProfileAppList already preserves the implemented home/server categories/icons/profile0.
source='package dev.mirrorlink.lab;\n/** Reference-style legacy layout: implemented VNC entries only; unsigned/untrusted. */\npublic final class ReferenceAppList {private ReferenceAppList() {}\n'
for label in ['SERVER','HOME','BOTH']:
 root=ET.fromstring(fixture(label).encode());root.remove(root.find('{'+DS+'}Signature'))
 source+='public static final String '+label+' = '+json.dumps(ET.tostring(convert(root),encoding='unicode'))+';\n'
(SRC/'ReferenceAppList.java').write_text(source+'}\n')
print('REFERENCE_LISTINGS_GENERATED VNC/home/profile0 only; no certificate/audio claims')
