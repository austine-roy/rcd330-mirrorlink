#!/usr/bin/env python3
"""Read-only client of an already phone-prepared USB session; never starts a helper or saves pixels."""
import socket,struct,time,urllib.request,urllib.parse,xml.etree.ElementTree as ET
phone='192.168.7.2';opener=urllib.request.build_opener(urllib.request.ProxyHandler({}))
urn='urn:schemas-upnp-org:service:TmApplicationServer:1'
body=('<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:LaunchApplication xmlns:u="'+urn+'"><AppID>0x1</AppID><ProfileID>0</ProfileID></u:LaunchApplication></s:Body></s:Envelope>').encode()
with opener.open(urllib.request.Request('http://'+phone+':49152/TmApplicationServer/control',data=body,headers={'SOAPAction':'"'+urn+'#LaunchApplication"'}),timeout=5) as r:uri=urllib.parse.urlsplit(ET.fromstring(r.read()).find('.//AppURI').text)
def exact(s,n):
 data=bytearray()
 while len(data)<n:
  chunk=s.recv(n-len(data))
  if not chunk:raise RuntimeError('RFB EOF')
  data.extend(chunk)
 return bytes(data)
with socket.create_connection((phone,uri.port),timeout=8) as s:
 assert exact(s,12)==b'RFB 003.008\n';s.sendall(b'RFB 003.008\n');assert exact(s,2)==b'\x01\x01';s.sendall(b'\x01');assert exact(s,4)==bytes(4);s.sendall(b'\x01')
 init=exact(s,24);assert init[:4]==struct.pack('>HH',800,480);name=exact(s,struct.unpack('>I',init[20:24])[0]);assert b'PHONE DISPLAY' in name,'Fresh phone capture required'
 start=time.monotonic();count=0
 while True:
  s.sendall(struct.pack('>BBHHHH',3,0,0,0,800,480));assert exact(s,4)==b'\0\0\0\x01';rect=exact(s,12);assert struct.unpack('>HHHHi',rect)==(0,0,800,480,0)
  left=800*480*4
  while left:
   n=len(s.recv(min(left,65536)))
   if n==0:raise RuntimeError('Early framebuffer EOF')
   left-=n
  count+=1;elapsed=time.monotonic()-start;print('PREPARED_FRAME_PASS elapsedSeconds='+str(round(elapsed,1))+' frames='+str(count)+' pixelsPersisted=false',flush=True)
  if elapsed>=210:break
  time.sleep(15)
 print('PREPARED_LONG_SESSION_PASS beyondThreeMinutes=true frames='+str(count),flush=True)
