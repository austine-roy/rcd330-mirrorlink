package dev.mirrorlink.lab;
import java.net.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class ReferenceServerTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format("%02x",b&255));return s.toString();}
 static byte[] extension(DataInputStream in,int type)throws Exception {
  check(in.readUnsignedByte()==128&&in.readUnsignedByte()==type,"extension "+type);byte[] b=new byte[in.readUnsignedShort()];in.readFully(b);return b;
 }
 static void send(DataOutputStream out,int type,byte[] data)throws Exception{out.write(ReferenceMirrorLinkWire.message(type,data));out.flush();}
 public static void main(String[]args)throws Exception {
  check(ReferenceMirrorLinkWire.framebufferBlockingDiagnostic(new byte[4]).contains("malformed=true"),"short blocking diagnostic");
  byte[] blocking=new byte[16];blocking[4]=3;blocking[5]=32;blocking[6]=1;blocking[7]=(byte)224;blocking[11]=2;blocking[12]=2;blocking[13]=8;
  String blockInfo=ReferenceMirrorLinkWire.framebufferBlockingDiagnostic(blocking);
  check(blockInfo.contains("appId=2 rect=0,0,800,480")&&blockInfo.contains("certificationStatusBit=true")&&blockInfo.contains("uiNotVisibleBit=true")&&blockInfo.contains("trailingBytes=2"),"structured blocking reason fields and bounds");

  Properties vectors=new Properties();try(InputStream in=Files.newInputStream(Paths.get("tests/fixtures/mirror-link-pi-wire.properties"))){vectors.load(in);}
  check(hex(ReferenceMirrorLinkWire.display(1,0)).equals(vectors.getProperty("display10")),"display matches pinned upstream vector");
  check(hex(ReferenceMirrorLinkWire.byeBye()).equals(vectors.getProperty("byebye")),"byebye vector");
  check(hex(ReferenceMirrorLinkWire.message(250,new byte[]{49,50,51})).equals(vectors.getProperty("unknownMessage")),"frame vector");
  Protocol p=new Protocol("ref");p.setDisplay(()->"VNC://127.0.0.1:5900");String normal=HomeEntryTest.listing(p,"");p.setReferenceMode();
  check(HomeEntryTest.listing(p,"").equals(ReferenceAppList.BOTH),"default reference entries");
  check(HomeEntryTest.listing(p,"appID=\"0x2\"").equals(ReferenceAppList.HOME),"home filter");
  check(HomeEntryTest.listing(p,"appID=\"0x1\"").equals(ReferenceAppList.SERVER),"server filter");
  for(String protocol:new String[]{"RTP","DAP","BTA2DP"})check(HomeEntryTest.listing(p,"protocolID=\""+protocol+"\"").equals("<appList/>"),"unsupported "+protocol+" absent");
  check(!p.description("http://127.0.0.1/").contains("X_mirrorLinkVersion"),"reference implicit legacy1.0");
  check(!ReferenceAppList.BOTH.contains("Signature")&&!ReferenceAppList.BOTH.contains("xmlns=")&&!ReferenceAppList.BOTH.contains("trustLevel"),"no synthetic trust claim/unqualified");
  check(new Protocol("default").description("http://127.0.0.1/").contains("X_mirrorLinkVersion")&&normal.equals(DummyAppList.XML),"default stays unchanged");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("ref-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true)) {
   server.enableReferenceMode();server.start();String base="http://127.0.0.1:"+server.port();
   String app=LifecycleTest.request(base,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter></AppListingFilter>");
   check(Protocol.xml(app).getElementsByTagName("AppListing").item(0).getTextContent().equals(ReferenceAppList.BOTH),"HTTP reference mode");
   String launch=LifecycleTest.request(base,"LaunchApplication","<AppID>0x2</AppID><ProfileID>0</ProfileID>");URI uri=new URI(Protocol.xml(launch).getElementsByTagName("AppURI").item(0).getTextContent());
   try(Socket viewer=new Socket(uri.getHost(),uri.getPort())) {
    DataInputStream in=TestScreenTest.handshake(viewer,true);DataOutputStream out=new DataOutputStream(viewer.getOutputStream());
    out.write(new byte[]{2,0,0,2});out.writeInt(-523);out.writeInt(-524);out.flush();
    byte[] display=extension(in,1);check(display.length==12&&display[0]==1&&display[1]==0,"legacy display");
    byte[] events=extension(in,3);check(events.length==28,"events sent immediately with display");
    for(int i=8;i<events.length;i++)check(events[i]==0,"no unsupported input capability");
    byte[] clientDisplay=new byte[14];clientDisplay[0]=1;clientDisplay[4]=3;clientDisplay[5]=32;clientDisplay[6]=1;clientDisplay[7]=(byte)224;send(out,2,clientDisplay);send(out,4,new byte[28]);
    send(out,12,new byte[]{0,3,0,0});check(Arrays.equals(extension(in,11),new byte[4]),"unknown device status, not requested value");
    send(out,250,new byte[]{1,2,3});
    out.writeByte(3);out.writeByte(0);out.writeShort(0);out.writeShort(0);out.writeShort(800);out.writeShort(480);out.flush();
    check(in.readUnsignedByte()==0&&in.readUnsignedByte()==0&&in.readUnsignedShort()==2,"context+pixel frame");
    byte[] rect=new byte[8];in.readFully(rect);check(in.readInt()==-524,"context encoding");check(in.readInt()==2&&in.readUnsignedShort()==0&&in.readUnsignedShort()==0&&in.readInt()==0x00010001,"home context no trust");in.readInt();in.readInt();
    in.readFully(rect);check(in.readInt()==0,"raw pixel rectangle");byte[] pixels=new byte[1536000];in.readFully(pixels);
    check(LifecycleTest.status(base,"0x2").equals("Foreground"),"real RFB initialized status");
    send(out,16,new byte[4]);check(extension(in,0).length==0&&in.read()==-1,"blocking request ends instead of bypass");
   }
   LifecycleTest.request(base,"TerminateApplication","<AppID>0x2</AppID><ProfileID>0</ProfileID>");check(LifecycleTest.status(base,"0x2").equals("Notrunning"),"terminate actual endpoint");
  }
  System.out.println("REFERENCE_SERVER_PASS upstream-vectors/legacy-list/filter/HTTP/launch/immediate-config/status/fullframe/blocking/terminate/default");
 }
}
