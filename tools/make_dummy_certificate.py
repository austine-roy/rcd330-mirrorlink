#!/usr/bin/env python3
"""Generate a deliberately untrusted certificate and pre-signed static app list.
Run with build/cert-tools/bin/python (lxml + cryptography). Private key stays in build/.
"""
from pathlib import Path
from datetime import datetime, timedelta, timezone
import base64
import hashlib
import json
import struct
import zlib
from lxml import etree as ET
from cryptography import x509
from cryptography.x509.oid import NameOID
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa, padding

ROOT = Path(__file__).resolve().parents[1]
out = ROOT / 'build/dummy-certificate'
out.mkdir(parents=True, exist_ok=True)
keyfile = out / 'dummy-private-key.pem'
if keyfile.exists():
    key = serialization.load_pem_private_key(keyfile.read_bytes(), password=None)
else:
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    keyfile.write_bytes(key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    keyfile.chmod(0o600)
certfile = out / 'dummy-certificate.pem'
if certfile.exists():
    cert = x509.load_pem_x509_certificate(certfile.read_bytes())
else:
    subject = x509.Name([x509.NameAttribute(NameOID.ORGANIZATION_NAME, 'MirrorLink Lab UNTRUSTED TEST ONLY'),
                         x509.NameAttribute(NameOID.COMMON_NAME, 'Dummy self-signed certificate - NOT CCC certified')])
    now = datetime.now(timezone.utc)
    cert = (x509.CertificateBuilder().subject_name(subject).issuer_name(subject).public_key(key.public_key())
            .serial_number(x509.random_serial_number()).not_valid_before(now-timedelta(minutes=5))
            .not_valid_after(now+timedelta(days=30)).add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
            .sign(key, hashes.SHA256()))
    certfile.write_bytes(cert.public_bytes(serialization.Encoding.PEM))
cert.public_key().verify(cert.signature, cert.tbs_certificate_bytes, padding.PKCS1v15(), cert.signature_hash_algorithm)
assert cert.public_key().public_numbers() == key.public_key().public_numbers()
cert_der = cert.public_bytes(serialization.Encoding.DER)
(out / 'dummy-certificate.der').write_bytes(cert_der)
# Code-generated RGB test-pattern icon: no OEM logo or certification mark.
def png_chunk(kind, data):
    return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data) & 0xffffffff)
colors = [(238, 62, 62), (250, 196, 50), (65, 190, 130), (55, 145, 240)]
rows = bytearray()
for y in range(128):
    rows.append(0)
    for x in range(128):
        color = colors[min(x // 32, 3)] if 18 <= x < 110 and 30 <= y < 92 else (20, 29, 42)
        if x in (14, 113) and 26 <= y <= 95 or y in (26, 95) and 14 <= x <= 113:
            color = (235, 240, 248)
        rows.extend(color)
png = (b'\x89PNG\r\n\x1a\n' + png_chunk(b'IHDR', struct.pack('>IIBBBBB',128,128,8,2,0,0,0))
       + png_chunk(b'IDAT', zlib.compress(bytes(rows))) + png_chunk(b'IEND', b''))
(out / 'static-test-icon.png').write_bytes(png)
icon_source = ('package dev.mirrorlink.lab;\n\n/** Generated RGB24 lab icon. */\npublic final class LabIcon {\n'
    + '    private LabIcon() {}\n    public static final String PATH = "/icons/static-test-v1.png";\n'
    + '    public static byte[] png() { return java.util.Base64.getDecoder().decode('
    + json.dumps(base64.b64encode(png).decode('ascii')) + '); }\n}\n')
(ROOT / 'app/src/main/java/dev/mirrorlink/lab/LabIcon.java').write_text(icon_source)
DS = 'http://www.w3.org/2000/09/xmldsig#'
C14N = 'http://www.w3.org/TR/2001/REC-xml-c14n-20010315'
root = ET.fromstring(b'<appList xmlns="urn:schemas-upnp-org:tmapplicationserver:applist-1-0"><app><appID>0x1</appID><name>MirrorLink Lab static test</name><description>Generated test pixels; dummy self-signed certificate; uncertified prototype</description><iconList><icon><mimetype>image/png</mimetype><width>128</width><height>128</height><depth>24</depth><url>/icons/static-test-v1.png</url></icon></iconList><remotingInfo><protocolID>VNC</protocolID></remotingInfo><appInfo><appCategory>0xF0000001</appCategory></appInfo><resourceStatus>free</resourceStatus></app></appList>')
b64 = lambda b: base64.b64encode(b).decode('ascii')
canonical = lambda node: ET.tostring(node, method='c14n', exclusive=False, with_comments=False)
digest = b64(hashlib.sha1(canonical(root)).digest())
sig = ET.SubElement(root, '{'+DS+'}Signature', nsmap={'ds': DS})
si = ET.SubElement(sig, '{'+DS+'}SignedInfo')
ET.SubElement(si, '{'+DS+'}CanonicalizationMethod', Algorithm=C14N)
ET.SubElement(si, '{'+DS+'}SignatureMethod', Algorithm=DS+'rsa-sha1')
ref = ET.SubElement(si, '{'+DS+'}Reference', URI='')
transforms = ET.SubElement(ref, '{'+DS+'}Transforms')
ET.SubElement(transforms, '{'+DS+'}Transform', Algorithm=DS+'enveloped-signature')
ET.SubElement(transforms, '{'+DS+'}Transform', Algorithm=C14N)
ET.SubElement(ref, '{'+DS+'}DigestMethod', Algorithm=DS+'sha1')
ET.SubElement(ref, '{'+DS+'}DigestValue').text = digest
signature = key.sign(canonical(si), padding.PKCS1v15(), hashes.SHA1())
ET.SubElement(sig, '{'+DS+'}SignatureValue').text = b64(signature)
info = ET.SubElement(sig, '{'+DS+'}KeyInfo')
ET.SubElement(ET.SubElement(info, '{'+DS+'}X509Data'), '{'+DS+'}X509Certificate').text = b64(cert_der)
xml = ET.tostring(root, encoding='unicode')
(out / 'signed-app-list.xml').write_text(xml)
source = 'package dev.mirrorlink.lab;\n\n/** Generated UNTRUSTED lab fixture. No private key or DAP credentials. */\npublic final class DummyAppList {\n    private DummyAppList() {}\n    public static final String XML = ' + json.dumps(xml) + ';\n}\n'
(ROOT / 'app/src/main/java/dev/mirrorlink/lab/DummyAppList.java').write_text(source)
print('DUMMY_CERTIFICATE_GENERATED selfSigned=true productionTrust=false validDays=30')
print('certificateSHA256=' + cert.fingerprint(hashes.SHA256()).hex())
