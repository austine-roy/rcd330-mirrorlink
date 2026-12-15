#!/usr/bin/env python3
"""Generate opt-in profile0 fixtures; sign with existing untrusted lab key only."""
from pathlib import Path
import re, json, copy, base64, hashlib
from lxml import etree as ET
from cryptography.hazmat.primitives import serialization, hashes
from cryptography.hazmat.primitives.asymmetric import padding
ROOT=Path(__file__).resolve().parents[1]
SRC=ROOT/'app/src/main/java/dev/mirrorlink/lab'
DS='http://www.w3.org/2000/09/xmldsig#'
NS='urn:schemas-upnp-org:tmapplicationserver:applist-1-0'
key=serialization.load_pem_private_key((ROOT/'build/dummy-certificate/dummy-private-key.pem').read_bytes(),None)
def fixture(file,name):
 text=(SRC/file).read_text()
 return json.loads(re.search(r'\b'+name+r'\s*=\s*("(?:[^"\\]|\\.)*")\s*;',text).group(1))
canonical=lambda n: ET.tostring(n,method='c14n',exclusive=False,with_comments=False)
b64=lambda b:base64.b64encode(b).decode()
values={}
for name,xml in [('SERVER',fixture('DummyAppList.java','XML')),('BOTH',fixture('HomeAppList.java','BOTH')),('HOME',fixture('HomeAppList.java','HOME'))]:
 root=ET.fromstring(xml.encode());sig=root.find('{'+DS+'}Signature');root.remove(sig)
 for app in root.findall('{'+NS+'}app'):
  node=ET.Element('{'+NS+'}allowedProfileIDs');node.text='0'
  app.insert(list(app).index(app.find('{'+NS+'}remotingInfo')),node)
 root=ET.fromstring(ET.tostring(root))
 digest=b64(hashlib.sha1(canonical(root)).digest());root.append(sig)
 si=sig.find('{'+DS+'}SignedInfo');si.find('.//{'+DS+'}DigestValue').text=digest
 sig.find('{'+DS+'}SignatureValue').text=b64(key.sign(canonical(si),padding.PKCS1v15(),hashes.SHA1()))
 values[name]=ET.tostring(root,encoding='unicode')
source='package dev.mirrorlink.lab;\n/** Generated opt-in profile0 listing; dummy signatures confer no trust. */\npublic final class ProfileAppList { private ProfileAppList() {}\n'
for name,xml in values.items():source+='public static final String '+name+' = '+json.dumps(xml)+';\n'
(SRC/'ProfileAppList.java').write_text(source+'}\n')
print('PROFILE_LISTINGS_GENERATED three independently signed subsets')
