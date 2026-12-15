#!/usr/bin/env python3
"""Generate one isolated namespace-free profile0 listing; lab dummy signature only."""
from pathlib import Path
import re,json,base64,hashlib,copy
from lxml import etree as ET
from cryptography.hazmat.primitives import serialization,hashes
from cryptography.hazmat.primitives.asymmetric import padding
ROOT=Path(__file__).resolve().parents[1];SRC=ROOT/'app/src/main/java/dev/mirrorlink/lab'
DS='http://www.w3.org/2000/09/xmldsig#';NS='urn:schemas-upnp-org:tmapplicationserver:applist-1-0'
text=(SRC/'ProfileAppList.java').read_text()
xml=json.loads(re.search(r'\bSERVER\s*=\s*("(?:[^"\\]|\\.)*")\s*;',text).group(1))
old=ET.fromstring(xml.encode());sig=copy.deepcopy(old.find('{'+DS+'}Signature'));old.remove(old.find('{'+DS+'}Signature'))
def unqualify(node):
 if not isinstance(node.tag,str) or ET.QName(node).namespace!=NS:raise ValueError('Unexpected namespace in base app list')
 result=ET.Element(ET.QName(node).localname)
 for k,v in node.attrib.items():result.set(k,v)
 result.text=node.text;result.tail=node.tail
 for child in node:result.append(unqualify(child))
 return result
root=unqualify(old)
b64=lambda b:base64.b64encode(b).decode()
canonical=lambda n:ET.tostring(n,method='c14n',exclusive=False,with_comments=False)
digest=b64(hashlib.sha1(canonical(root)).digest())
# Rebuild the signature namespace context under the new unqualified document.
sig=ET.fromstring(ET.tostring(sig));root.append(sig)
ET.cleanup_namespaces(root)
si=sig.find('{'+DS+'}SignedInfo');si.find('.//{'+DS+'}DigestValue').text=digest
key=serialization.load_pem_private_key((ROOT/'build/dummy-certificate/dummy-private-key.pem').read_bytes(),None)
sig.find('{'+DS+'}SignatureValue').text=b64(key.sign(canonical(si),padding.PKCS1v15(),hashes.SHA1()))
xml=ET.tostring(root,encoding='unicode')
(SRC/'UnqualifiedAppList.java').write_text('package dev.mirrorlink.lab;\n/** Experimental unqualified profile0 listing; untrusted dummy signature. */\npublic final class UnqualifiedAppList { private UnqualifiedAppList() {}\npublic static final String XML = '+json.dumps(xml)+';\n}\n')
print('UNQUALIFIED_LISTING_GENERATED profile0 retained; dummy signature only')
