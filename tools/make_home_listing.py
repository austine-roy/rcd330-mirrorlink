#!/usr/bin/env python3
"""Generate signed lab home-entry fixtures; existing default fixture stays unchanged."""
import runpy, copy, json
from pathlib import Path
s=runpy.run_path(str(Path(__file__).with_name('make_dummy_certificate.py')))
ET=s['ET']; DS=s['DS']; canonical=s['canonical']; b64=s['b64']; key=s['key']; hashes=s['hashes']; padding=s['padding']; hashlib=s['hashlib']
base=ET.fromstring(s['xml'].encode()); base.remove(base.find('{'+DS+'}Signature'))
ns='{urn:schemas-upnp-org:tmapplicationserver:applist-1-0}'
home=copy.deepcopy(base[0]); home.find(ns+'appID').text='0x2'; home.find(ns+'name').text='MirrorLink Lab status'
home.find(ns+'description').text='Generated lab status screen; no phone capture; uncertified prototype'
home.find(ns+'appInfo/'+ns+'appCategory').text='0x00010001'
values={}
for label,apps in [('BOTH',[base[0],home]),('HOME',[home])]:
 root=ET.Element('appList',nsmap={None:ns[1:-1]})
 # Parse after serialization so element namespaces are explicit before canonicalization.
 for app in apps:root.append(copy.deepcopy(app))
 root=ET.fromstring(ET.tostring(root))
 digest=b64(hashlib.sha1(canonical(root)).digest())
 sig=copy.deepcopy(ET.fromstring(s['xml'].encode()).find('{'+DS+'}Signature'));root.append(sig)
 si=sig.find('{'+DS+'}SignedInfo');si.find('.//{'+DS+'}DigestValue').text=digest
 sig.find('{'+DS+'}SignatureValue').text=b64(key.sign(canonical(si),padding.PKCS1v15(),hashes.SHA1()))
 values[label]=ET.tostring(root,encoding='unicode')
source='package dev.mirrorlink.lab;\n/** Generated untrusted experimental listing subsets. */\npublic final class HomeAppList { private HomeAppList() {}\n'
for label,xml in values.items():source+='public static final String '+label+' = '+json.dumps(xml)+';\n'
source+='}\n';(s['ROOT']/'app/src/main/java/dev/mirrorlink/lab/HomeAppList.java').write_text(source)
print('HOME_LISTINGS_GENERATED dummy signatures only; default unchanged')
