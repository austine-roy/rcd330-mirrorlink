package dev.mirrorlink.lab;
import java.net.*;
import java.io.*;
import java.util.*;
public final class RfbIdleTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[]args)throws Exception {
  InetAddress loop=InetAddress.getByName("127.0.0.1");List<String> logs=Collections.synchronizedList(new ArrayList<>());
  try(TestScreenServer server=new TestScreenServer(loop,p->true,logs::add,200)) {
   server.setFrameSource(PhoneFrames::snapshot);server.start();try(Socket viewer=new Socket(loop,server.port())) {
    DataInputStream in=TestScreenTest.handshake(viewer);TestScreenTest.frame(viewer,in,0,0,1,1,4);
    long token=PhoneFrames.begin();int[] rgb=new int[800*480];Arrays.fill(rgb,0x112233);PhoneFrames.publish(token,rgb);
    Thread.sleep(650);check(server.clientReady(),"idle keeps valid client");
    check(Arrays.equals(TestScreenTest.frame(viewer,in,0,0,1,1,4),new byte[]{0x33,0x22,0x11,0}),"resumes with latest capture after several read timeouts");
    PhoneFrames.end(token);
    // A partially received SetPixelFormat must not restart parsing at an unknown offset.
    viewer.getOutputStream().write(new byte[]{0,0});viewer.getOutputStream().flush();check(in.read()==-1,"partial-message timeout still closes");
   }
  }
  PhoneFrames.revoke();
  check(logs.stream().anyMatch(x->x.startsWith("RFB_WAITING_FOR_REQUEST")),"idle diagnostics");
  check(logs.stream().anyMatch(x->x.startsWith("RFB_UPDATE_REQUEST"))&&logs.stream().anyMatch(x->x.startsWith("RFB_UPDATE_SENT")),"bounded timing diagnostics");
  System.out.println("RFB_IDLE_PASS between-message pause/resume; incomplete framing timeout retained; metadata/timing logs");
 }
}
