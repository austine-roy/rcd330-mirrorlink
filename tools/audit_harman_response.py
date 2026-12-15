#!/usr/bin/env python3
"""Audit selected saved SOAP/XML rules. Host XML parsing, NOT firmware emulation.
No trust validation, network, ADB, or proprietary code execution.
"""
from pathlib import Path
from xml.etree import ElementTree as ET
import hashlib,json
ROOT=Path(__file__).resolve().parents[1]
SOAP='http://schemas.xmlsoap.org/soap/envelope/'
APP='urn:schemas-upnp-org:service:TmApplicationServer:1'
NS='urn:schemas-upnp-org:tmapplicationserver:applist-1-0'
def escape(s):
 for a,b in [('&','&amp;'),('<','&lt;'),('>','&gt;'),('"','&quot;'),("'",'&apos;')]:s=s.replace(a,b)
 return s
def envelope(inner,field='AppListing'):
 return ('<?xml version="1.0"?><s:Envelope xmlns:s="'+SOAP+'" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:GetApplicationListResponse xmlns:u="'+APP+'"><'+field+'>'+escape(inner)+'</'+field+'></u:GetApplicationListResponse></s:Body></s:Envelope>').encode()
def audit(raw):
 try:
  outer=ET.fromstring(raw);body=outer.find('{'+SOAP+'}Body')
  if body is None:raise ValueError('missing SOAP Body')
  response=body.find('{'+APP+'}GetApplicationListResponse')
  if response is None:raise ValueError('missing response element')
  fields=[n for n in response if n.tag=='AppListing']
  if len(fields)!=1:raise ValueError('expected one AppListing field')
  field=fields[0]
  if len(field):raise ValueError('AppListing must contain encoded text for this selected audit')
  nested=field.text or '';tree=ET.fromstring(nested)
  if tree.tag not in ['appList','{'+NS+'}appList']:raise ValueError('wrong appList root')
  ns=('{'+NS+'}') if tree.tag.startswith('{') else ''
  apps=[]
  for app in tree.findall(ns+'app'):
   ident=app.findtext(ns+'appID');name=app.findtext(ns+'name');protocol=app.findtext(ns+'remotingInfo/'+ns+'protocolID')
   if ident is None or name is None or protocol is None:raise ValueError('missing appID/name/protocolID')
   apps.append({'appID':ident,'namePresent':bool(name),'protocol':protocol,'iconCount':len(app.findall(ns+'iconList/'+ns+'icon'))})
  return {'pass':True,'appCount':len(apps),'tokens':';'.join(a['appID'] for a in apps),'apps':apps,'nestedSha256':hashlib.sha256(nested.encode()).hexdigest()}
 except (ET.ParseError,ValueError) as e:return {'pass':False,'reason':str(e)}
def main():
 fixtures=[('build/reference-default-soap.xml','44f72cba1b7a06939917b6f60f5dd67a35a1e5f7970221b2e809af969b9fa333'),('build/reference-home-soap.xml','f8125ed33798f692ffde6d8cd144ffb0f9644d1158438d96512867604d6f872b')]
 results=[]
 for rel,expected in fixtures:
  raw=(ROOT/rel).read_bytes();sha=hashlib.sha256(raw).hexdigest();assert sha==expected
  r=audit(raw);assert r['pass'];results.append({'fixture':rel,'provenance':'Saved reconstructed SOAP, byte hash matches logged car response fingerprint','sha256':sha,'bytes':len(raw),'audit':r})
 unsigned=(ROOT/'build/legacy-unsigned-usb-received-app-list.xml').read_text();raw=envelope(unsigned);sha=hashlib.sha256(raw).hexdigest()
 assert sha=='d660f5312b33234a4085f900d5b0d23d10106eacf8c0c045f7f7c7375f69af54'
 r=audit(raw);assert r['pass'];results.append({'fixture':'Reconstructed envelope over saved actual-USB unsigned XML','provenance':'Envelope reconstructed from Protocol; byte hash matches fourteenth/fifteenth car listing fingerprint','sha256':sha,'bytes':len(raw),'audit':r})
 minimal='<appList><app><appID>0x1</appID><name>Lab</name><remotingInfo><protocolID>VNC</protocolID></remotingInfo></app></appList>'
 controls={
  'wrong_output_field':envelope(minimal,'Listing'),
  'double_escaped_listing':envelope(escape(minimal)),
  'missing_name':envelope(minimal.replace('<name>Lab</name>','')),
  'missing_protocol':envelope(minimal.replace('<protocolID>VNC</protocolID>','')),
  'wrong_nested_root':envelope(minimal.replace('appList','list')),
  'truncated_soap':envelope(minimal)[:-30],
 }
 negative={name:audit(raw) for name,raw in controls.items()};assert all(not r['pass'] for r in negative.values())
 empty=audit(envelope('<appList/>'));assert empty['pass'] and empty['appCount']==0
 report={'scope':'Selected structural host audit, not proprietary parser/acceptance/signature/schema emulation','fixtures':results,'negativeControls':negative,'emptyListControl':empty,'limit':'Cannot establish actual Harman/Allegro parsing, SDK lifecycle or UI outcome; negative controls exercise this audit only'}
 out=ROOT/'build/firmware-research/harman-k3342/saved-response-audit.json';out.write_text(json.dumps(report,indent=2)+'\n')
 print(f'PASS: {len(results)} fingerprint-matched response variants, {len(negative)} negative controls, empty-list control. Host audit only.')
if __name__=='__main__':main()
