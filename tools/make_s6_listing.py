#!/usr/bin/env python3
"""Generate isolated GPL-3.0 s6-audio-home listing experiment from pinned upstream."""
import ast, html, json
from pathlib import Path
from types import SimpleNamespace
from xml.etree import ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
upstream=ROOT/'build/reference-mirror-link-pi/src/mlpi/soap.py'
module=ast.parse(upstream.read_text())
fn=next(n for n in module.body if isinstance(n,ast.FunctionDef) and n.name=='render_app_listing')
fn.returns=None
for arg in fn.args.args: arg.annotation=None
scope=dict(_xml_escape=html.escape, APPLIST_NS='urn:schemas-upnp-org:tmapplicationserver:applist-1-0',VNC_APP_ID='0x00000001',HOME_APP_ID='0x00000002',VNC_APP_ID_INT=1,RTP_APPS=[('0x00000005',99,'out',10500),('0x00000006',98,'out',10500),('0x00000007',99,'in',10600),('0x00000008',98,'in',10600)])
exec(compile(ast.Module(body=[fn],type_ignores=[]),str(upstream),'exec'),scope)
variant=SimpleNamespace(applist_namespace=False,allowed_profile_ids=True,cert_url=False,app_category='0xF0000001',app_trust_level='0x80',display_content_category='',audio_info=False,home_app=True,context_app_category='0x00010001',context_trust_level='0x0080',rtp_apps=True,bt_apps=False,dap=False)
ctx=SimpleNamespace(address='192.168.7.2',http_port=49152,app_name='MirrorLink Lab static test',home_app_name='MirrorLink Lab status',app_status={},bt_address=lambda:'')
xml=scope['render_app_listing'](ctx,variant)
(ROOT/'tests/fixtures/s6-audio-home-upstream.xml').write_text(xml+'\n')
root=ET.fromstring(xml)
for app in root.findall('app'):
 if app.findtext('remotingInfo/protocolID')=='VNC':
  app.find('iconList/icon/url').text='/icons/static-test-v1.png'
  desc=app.find('description')
  if desc is None:desc=ET.SubElement(app,'description')
  desc.text='Generated lab screen; uncertified s6-audio-home listing experiment'
 else: app.find('description').text+='; listing experiment only; no audio transport'
xml=ET.tostring(root,encoding='unicode')
(ROOT/'app/src/main/java/dev/mirrorlink/lab/S6AudioHomeList.java').write_text('// SPDX-License-Identifier: GPL-3.0-only\npackage dev.mirrorlink.lab;\n/** Isolated upstream listing simulation, not certification or working audio. */\npublic final class S6AudioHomeList { private S6AudioHomeList() {}\npublic static final String XML = '+json.dumps(xml)+';\n}\n')
print('S6_LISTING_GENERATED six entries; RTP metadata only; no credentials')
