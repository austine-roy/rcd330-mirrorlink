package dev.mirrorlink.lab;
import java.net.*;
import java.io.*;
import java.util.*;
public final class PhoneFramesTest {
 static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
 public static void main(String[]args)throws Exception {
  java.nio.ByteBuffer plane=java.nio.ByteBuffer.allocate(24);
  for(int offset:new int[]{0,4,12,16}){plane.put(offset,(byte)0x11);plane.put(offset+1,(byte)0x22);plane.put(offset+2,(byte)0x33);}
  check(Arrays.equals(PhoneFrames.decodeRgba(plane,2,2,12,4),new int[]{0x112233,0x112233,0x112233,0x112233}),"RGBA padded row stride");
  try{PhoneFrames.decodeRgba(java.nio.ByteBuffer.allocate(2),2,2,12,4);throw new AssertionError("short plane accepted");}catch(IllegalArgumentException expected){}
  int[] rgb=new int[800*480];Arrays.fill(rgb,0x112233);
  long token=PhoneFrames.begin(100);check(PhoneFrames.snapshot(100)==null,"no frames before capture");
  check(!PhoneFrames.publish(token,new int[1],101),"size bound");check(PhoneFrames.publish(token,rgb,101),"publish");
  rgb[0]=0;check(PhoneFrames.snapshot(102).rgb(0,0)==0x112233,"immutable frame");
  check(PhoneFrames.snapshot(2000000101L)==null,"stale frames hidden");
  long next=PhoneFrames.begin(1000);check(!PhoneFrames.publish(token,rgb,1001),"old callback rejected");
  PhoneFrames.end(token);check(PhoneFrames.publish(next,rgb,1002),"old stop cannot revoke new session");
  check(!PhoneFrames.publish(next,rgb,180000001000L)&&PhoneFrames.snapshot(180000001000L)==null,"bounded session");PhoneFrames.revoke();
  token=PhoneFrames.begin();Arrays.fill(rgb,0x112233);check(PhoneFrames.publish(token,rgb),"live source");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(TestScreenServer server=new TestScreenServer(loop,p->true,m->{})) {
   server.setFrameSource(PhoneFrames::snapshot);server.start();
   try(Socket viewer=new Socket(loop,server.port())) {
    DataInputStream in=TestScreenTest.handshake(viewer,false,true);
    byte[] pixels=TestScreenTest.frame(viewer,in,0,0,1,1,4);
    check(Arrays.equals(pixels,new byte[]{0x33,0x22,0x11,0}),"actual capture source in32bit RFB");
    DataOutputStream out=new DataOutputStream(viewer.getOutputStream());
    out.write(new byte[]{0,0,0,0,16,16,0,1,0,31,0,63,0,31,11,5,0,0,0,0});
    pixels=TestScreenTest.frame(viewer,in,0,0,1,1,2);check(Arrays.equals(pixels,new byte[]{6,17}),"RGB565 source");
    PhoneFrames.end(token);pixels=TestScreenTest.frame(viewer,in,0,0,1,1,2);check(Arrays.equals(pixels,new byte[]{0,0}),"revoked falls back to generated not frozen capture");
    check(!PhoneFrames.publish(token,rgb),"revoked callback cannot publish");
   }
  }finally{PhoneFrames.revoke();}
  token=PhoneFrames.begin();PhoneFrames.publish(token,rgb);
  try(DiscoveryServer server=new DiscoveryServer("scope-test",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true)) {
   server.enableReferenceMode();server.start();String base="http://127.0.0.1:"+server.port();
   String response=LifecycleTest.request(base,"LaunchApplication","<AppID>0x1</AppID><ProfileID>0</ProfileID>");
   URI uri=new URI(Protocol.xml(response).getElementsByTagName("AppURI").item(0).getTextContent());
   try(Socket viewer=new Socket(uri.getHost(),uri.getPort())) {
    DataInputStream in=TestScreenTest.handshake(viewer,false);byte[] bytes=TestScreenTest.frame(viewer,in,0,0,1,1,4);
    check(Arrays.equals(bytes,new byte[4]),"non-USB discovery does not attach live capture even when active");
   }
  }finally{PhoneFrames.revoke();}
  System.out.println("PHONE_FRAMES_PASS in-memory/immutable/generation/revoke/expiry/stale/actualRFB32+16/fallback");
 }
}
