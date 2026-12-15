/* SPDX-License-Identifier: GPL-3.0-only
 * Android adaptation of rsyrnicki/mirror-link-pi mirrorlink_vnc.py / rfb.py.
 * Pinned source and attribution: third_party/mirror-link-pi/NOTICE.md.
 * Modifications: bounded Java framing; fixed generated display; no input claims;
 * unknown device status and fail-closed blocking, no trusted provenance.
 */
package dev.mirrorlink.lab;
import java.io.*;
public final class ReferenceMirrorLinkWire {
 private ReferenceMirrorLinkWire() {}
 /** Diagnostic only: ETSI TS103544-2 table20. Never changes blocking policy. */
 public static String framebufferBlockingDiagnostic(byte[] payload) {
  if(payload.length<14)return "ML_FRAMEBUFFER_BLOCK malformed=true bytes="+payload.length+" expectedMin=14";
  java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(payload).order(java.nio.ByteOrder.BIG_ENDIAN);
  int x=b.getShort()&65535,y=b.getShort()&65535,w=b.getShort()&65535,h=b.getShort()&65535;
  long app=b.getInt()&0xffffffffL;int reason=b.getShort()&65535;
  return "ML_FRAMEBUFFER_BLOCK appId="+app+" rect="+x+","+y+","+w+","+h
   +" reasonMask="+reason+" certificationStatusBit="+((reason&8)!=0)
   +" uiNotVisibleBit="+((reason&512)!=0)+" layoutUnsupportedBit="+((reason&1024)!=0)
   +" legacyCategoryTrustRuleBits="+(reason&55)+" unknownBits="+(reason&~(55|8|256|512|1024))
   +" trailingBytes="+(payload.length-14)+" action=end-session";
 }
 public static byte[] message(int type,byte[] payload)throws IOException {
  if(type<0||type>255||payload.length>65535)throw new IOException("Extension bounds");
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);
  out.writeByte(128);out.writeByte(type);out.writeShort(payload.length);out.write(payload);return bytes.toByteArray();
 }
 public static byte[] display(int major,int minor)throws IOException {
  if(major!=1||minor<0||minor>3)throw new IOException("Unsupported version");
  ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(b);
  out.writeByte(major);out.writeByte(minor);out.writeShort(0);out.writeShort(1);out.writeShort(1);out.writeInt(0x00010001);
  return message(1,b.toByteArray());
 }
 public static byte[] generatedScreenEvents()throws IOException {
  byte[] body=new byte[28];byte[] lang={'e','n','I','N','e','n','I','N'};System.arraycopy(lang,0,body,0,8);
  return message(3,body); // No phone input/knob/pointer capability implemented.
 }
 public static byte[] unknownStatus()throws IOException {return message(11,new byte[4]);}
 public static byte[] byeBye()throws IOException {return message(0,new byte[0]);}
}
