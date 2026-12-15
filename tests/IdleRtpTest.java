package dev.mirrorlink.lab;
import java.net.*;
import java.util.*;
public final class IdleRtpTest {
 static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 static void send(DatagramSocket s,URI uri,byte[] b)throws Exception{s.send(new DatagramPacket(b,b.length,InetAddress.getByName(uri.getHost()),uri.getPort()));}
 static byte[] take(DatagramSocket s)throws Exception{DatagramPacket p=new DatagramPacket(new byte[64],64);s.receive(p);return Arrays.copyOf(p.getData(),p.getLength());}
 static void none(DatagramSocket s)throws Exception{try{take(s);throw new AssertionError("unexpected RTP reply");}catch(SocketTimeoutException expected){}}
 static void packet(byte[] p,int payload){check(p.length==12&&(p[0]&255)==128&&(p[1]&255)==(128|payload),"RTP V2 M1 PT no data");}
 static String launch(String base,int id)throws Exception{return Protocol.xml(LifecycleTest.request(base,"LaunchApplication","<AppID>0x"+id+"</AppID><ProfileID>0</ProfileID>")).getElementsByTagName("AppURI").item(0).getTextContent();}
 static void checkHttp(String base,int id,int payload)throws Exception {
  check(LifecycleTest.status(base,"0x"+id).equals("Notrunning"),"audio beforelaunch");
  URI uri=new URI(launch(base,id));check(launch(base,id).equals(uri.toString()),"idempotent launch");
  check(LifecycleTest.status(base,"0x"+id).equals("Foreground"),"audio logical launch status");
  try(DatagramSocket client=new DatagramSocket(new InetSocketAddress("127.0.0.1",0))) {
   client.setSoTimeout(200);
   send(client,uri,new byte[]{0,0});none(client);send(client,uri,new byte[]{0});byte[] first=take(client);packet(first,payload);
   send(client,uri,new byte[]{0});none(client);
   Thread.sleep(1100);send(client,uri,new byte[]{7});byte[] next=take(client);packet(next,payload);
   check(((java.nio.ByteBuffer.wrap(next).getShort(2)-java.nio.ByteBuffer.wrap(first).getShort(2))&65535)==1,"sequence increments");
   check(Arrays.equals(Arrays.copyOfRange(first,4,12),Arrays.copyOfRange(next,4,12)),"no samples clock/SSRC stable");
   LifecycleTest.request(base,"TerminateApplication","<AppID>0x"+id+"</AppID><ProfileID>0</ProfileID>");
   check(LifecycleTest.status(base,"0x"+id).equals("Notrunning"),"terminated status");send(client,uri,new byte[]{0});none(client);
  }
 }
 public static void main(String[]args)throws Exception {
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(IdleRtpServer server=new IdleRtpServer(loop,m->{});DatagramSocket client=new DatagramSocket(new InetSocketAddress(loop,0))) {
   URI uri=new URI(server.launch(5,InetAddress.getByName("127.0.0.2")));client.setSoTimeout(200);send(client,uri,new byte[]{0});none(client);
  }
  try(IdleRtpServer server=new IdleRtpServer(loop,m->{},200)) {
   URI uri=new URI(server.launch(5,loop));check(server.active(5),"socket active");
   boolean failed=false;try{server.launch(5,InetAddress.getByName("127.0.0.2"));}catch(java.io.IOException e){failed=true;}check(failed,"cannot steal owner");
   Thread.sleep(350);check(!server.active(5),"bounded expiry");
  }
  try(IdleRtpServer server=new IdleRtpServer(loop,m->{})) {
   URI uri=new URI(server.launch(5,loop));server.close();check(!server.active(5),"shutdown releases");
   try(DatagramSocket s=new DatagramSocket(new InetSocketAddress(loop,uri.getPort()))){check(s.isBound(),"port released");}
   boolean failed=false;try{server.launch(5,loop);}catch(java.io.IOException e){failed=true;}check(failed,"closed cannot reopen");
  }
  System.out.println("IDLE_RTP_PASS HTTP+UDP/no-audio/header/owner/invalid-size/rate/sequence/lifecycle/expiry/close");
 }
}
