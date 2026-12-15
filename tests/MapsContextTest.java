package dev.mirrorlink.lab;
import java.net.*;import java.io.*;import java.util.concurrent.atomic.AtomicBoolean;
public final class MapsContextTest {
 static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
 static void frame(DataOutputStream out,DataInputStream in,boolean nav)throws Exception{
  out.writeByte(3);out.writeByte(0);out.writeShort(0);out.writeShort(0);out.writeShort(1);out.writeShort(1);out.flush();
  check(in.readUnsignedByte()==0&&in.readUnsignedByte()==0&&in.readUnsignedShort()==2,"two rectangles");
  for(int i=0;i<4;i++)in.readUnsignedShort();check(in.readInt()==-524,"context encoding");
  check(in.readInt()==(nav?17:0),"own navigation or unknown app");
  check(in.readUnsignedShort()==0&&in.readUnsignedShort()==0,"no trusted provenance");
  check(in.readInt()==(nav?0x50000:0),"navigation category gated");
  check(in.readInt()==(nav?0x10:0)&&in.readInt()==0,"navigation content and rules");
  for(int i=0;i<4;i++)in.readUnsignedShort();check(in.readInt()==0,"raw pixels");in.readInt();
 }
 public static void main(String[]args)throws Exception{
  long capture=PhoneFrames.begin();PhoneFrames.publish(capture,new int[800*480]);AtomicBoolean nav=new AtomicBoolean(true);
  try(TestScreenServer server=new TestScreenServer(InetAddress.getLoopbackAddress(),p->true,m->{})){
   server.setReferenceMode(true);server.setFrameSource(PhoneFrames::snapshot);server.setDisplayedApp(()->17);server.setNavigationCapture(nav::get);server.start();
   try(Socket s=new Socket(InetAddress.getLoopbackAddress(),server.port())){
    DataInputStream in=TestScreenTest.handshake(s,true,true);DataOutputStream out=new DataOutputStream(s.getOutputStream());
    out.write(new byte[]{2,0,0,2});out.writeInt(-523);out.writeInt(-524);out.flush();ReferenceServerTest.extension(in,1);ReferenceServerTest.extension(in,3);
    byte[] display=new byte[14];display[0]=1;ReferenceServerTest.send(out,2,display);ReferenceServerTest.send(out,4,new byte[28]);
    frame(out,in,true);nav.set(false);frame(out,in,false);
   }
  }finally{PhoneFrames.end(capture);MapsNavigation.select(false);}
  System.out.println("MAPS_CONTEXT_PASS actual RFB ownID/navigation/category/content/untrusted/revoke");
 }
}
