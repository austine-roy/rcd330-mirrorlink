#!/usr/bin/env python3
"""Code-rendered status UI; Pillow is needed only when regenerating this asset."""
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
import base64,zlib,json
root=Path(__file__).resolve().parents[1]
image=Image.new('RGB',(800,480),(17,25,37));d=ImageDraw.Draw(image)
fontpath='/System/Library/Fonts/Menlo.ttc'
def font(size):return ImageFont.truetype(fontpath,size)
d.rectangle((0,0,799,90),fill=(30,66,94))
d.text((32,24),'MirrorLink Lab',font=font(34),fill='white')
d.text((32,120),'STATUS SCREEN',font=font(25),fill=(94,211,174))
for y,text in [(178,'Generated display is connected.'),(220,'Phone screen capture: not implemented'),(262,'Audio and touch control: not implemented'),(304,'Certification: untrusted lab prototype')]:
 d.text((32,y),text,font=font(20),fill=(230,236,244))
d.line((32,367,768,367),fill=(75,95,115),width=2)
d.text((32,392),'Parked test only - session ends automatically',font=font(17),fill=(175,192,210))
(root/'build/lab-status-screen.png').parent.mkdir(exist_ok=True)
image.save(root/'build/lab-status-screen.png')
encoded=base64.b64encode(zlib.compress(image.tobytes())).decode()
s='''package dev.mirrorlink.lab;
/** Code-rendered lab status UI; no phone pixels or trusted identity. */
public final class LabStatusScreen {
 private LabStatusScreen() {}
 private static final byte[] RGB = load();
 private static byte[] load() {
  try {
   byte[] packed = java.util.Base64.getDecoder().decode(PACKED);
   java.io.InputStream in = new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(packed));
   byte[] data = new byte[800*480*3]; int offset=0;
   while(offset<data.length) { int n=in.read(data,offset,data.length-offset); if(n<0)throw new java.io.IOException("short status asset"); offset+=n; }
   if(in.read()!=-1)throw new java.io.IOException("long status asset"); in.close(); return data;
  } catch(java.io.IOException e) { throw new ExceptionInInitializerError(e); }
 }
 public static int rgb(int x,int y) { int p=(y*800+x)*3; return ((RGB[p]&255)<<16)|((RGB[p+1]&255)<<8)|(RGB[p+2]&255); }
 private static final String PACKED = '''+json.dumps(encoded)+''';
}
'''
# PACKED must be initialized before RGB, despite its constant value being inlined by javac.
(root/'app/src/main/java/dev/mirrorlink/lab/LabStatusScreen.java').write_text(s)
print('Status asset generated',len(encoded))
