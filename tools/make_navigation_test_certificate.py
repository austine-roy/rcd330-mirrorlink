#!/usr/bin/env python3
"""Own navigation metadata certificate for lab inspection, never CCC-approved.
Run build/cert-tools/bin/python. Public asset only; key stays ignored/mode0600.
"""
from pathlib import Path
from datetime import datetime,timedelta,timezone
import uuid
from cryptography import x509
from cryptography.x509.oid import NameOID,ObjectIdentifier
from cryptography.hazmat.primitives import serialization,hashes
from cryptography.hazmat.primitives.asymmetric import rsa,padding
ROOT=Path(__file__).resolve().parents[1]
out=ROOT/'build/navigation-test-certificate';out.mkdir(parents=True,exist_ok=True)
k=out/'private-key.pem'
if k.exists():key=serialization.load_pem_private_key(k.read_bytes(),None)
else:
 key=rsa.generate_private_key(public_exponent=65537,key_size=2048)
 k.write_bytes(key.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.NoEncryption()))
k.chmod(0o600)
identity=str(uuid.uuid5(uuid.NAMESPACE_URL,'dev.mirrorlink.lab/maps-navigation-test'))
# No ACMS entity, restricted-region claim, vendor ID or third-party signing key.
metadata=('<?xml version="1.0"?><certificate><version><majorVersion>1</majorVersion><minorVersion>0</minorVersion></version><appIdentifier>'+identity+'</appIdentifier><appListEntry><name>MirrorLink Lab Maps navigation bridge - UNTRUSTED TEST</name><description>Independent user-selected navigation view; NOT CCC certified or drive-approved</description><appInfo><appCategory>0x00050000</appCategory></appInfo><displayInfo><contentCategory>0x00000010</contentCategory><orientation>landscape</orientation></displayInfo></appListEntry></certificate>').encode()
subject=x509.Name([x509.NameAttribute(NameOID.ORGANIZATION_NAME,'MirrorLink Lab UNTRUSTED TEST ONLY'),x509.NameAttribute(NameOID.COMMON_NAME,'Navigation test - NOT drive certified')])
now=datetime.now(timezone.utc)
cert=(x509.CertificateBuilder().subject_name(subject).issuer_name(subject).public_key(key.public_key()).serial_number(x509.random_serial_number()).not_valid_before(now-timedelta(minutes=5)).not_valid_after(now+timedelta(days=30)).add_extension(x509.BasicConstraints(ca=False,path_length=None),True).add_extension(x509.UnrecognizedExtension(ObjectIdentifier('1.3.6.1.4.1.41577.2.1'),metadata),False).sign(key,hashes.SHA256()))
cert.public_key().verify(cert.signature,cert.tbs_certificate_bytes,padding.PKCS1v15(),cert.signature_hash_algorithm)
(out/'navigation-test.pem').write_bytes(cert.public_bytes(serialization.Encoding.PEM))
asset=ROOT/'app/src/main/assets/navigation-test.cer';asset.parent.mkdir(exist_ok=True);asset.write_bytes(cert.public_bytes(serialization.Encoding.DER))
(out/'metadata.xml').write_bytes(metadata)
print('NAVIGATION_TEST_CERT_PASS own subject/key; public asset only; no drive certification')
