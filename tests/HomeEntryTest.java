package dev.mirrorlink.lab;
import java.net.*;
import java.io.*;
public final class HomeEntryTest {
 static void check(boolean ok,String label) {if(!ok)throw new AssertionError(label);}
 static String listing(Protocol p,String filter) throws Exception {
  return Protocol.xml(TestScreenTest.call(p,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter>"+Protocol.escape(filter)+"</AppListingFilter>").body).getElementsByTagName("AppListing").item(0).getTextContent();
 }
 public static void main(String[] args) throws Exception {
  Protocol p=new Protocol("home");p.setHomeListing(true);p.setDisplay(()->"VNC://127.0.0.1:5900");
  check(listing(p,"*").equals(HomeAppList.BOTH),"both signed entries");
  check(listing(p,"appID=\"0x2\"").equals(HomeAppList.HOME),"home ID filter");
  check(listing(p,"appInfo@appCategory=\"0x00010001\"").equals(HomeAppList.HOME),"home category filter");
  check(listing(p,"appCategory=\"0xF0000001\"").equals(DummyAppList.XML),"server category retains old fixture");
  check(listing(p,"protocolId=\"RTP\"").equals("<appList/>"),"no fake audio");
  check(DummyCertificateTest.verify(HomeAppList.BOTH)&&DummyCertificateTest.verify(HomeAppList.HOME),"independent signature verifier checks subsets");
  check(!DummyCertificateTest.verify(HomeAppList.HOME.replace("Lab status","Lab altered")),"tamper rejected");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("home-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true,true)) {
   server.start();String base="http://127.0.0.1:"+server.port();
   String home="<AppID>0x2</AppID><ProfileID>0</ProfileID>", standalone=home.replace("0x2","0x1");
   check(LifecycleTest.status(base,"0x2").equals("Notrunning"),"home initially stopped");
   URI uri=new URI(Protocol.xml(LifecycleTest.request(base,"LaunchApplication",home)).getElementsByTagName("AppURI").item(0).getTextContent());
   try(Socket viewer=new Socket(uri.getHost(),uri.getPort())) {
    DataInputStream in=TestScreenTest.handshake(viewer);
    byte[] data=TestScreenTest.frame(viewer,in,0,0,800,480,4);
    for(int y=0;y<480;y++)for(int x=0;x<800;x++) {
     int at=(y*800+x)*4,rgb=LabStatusScreen.rgb(x,y);
     check((data[at]&255)==(rgb&255)&&(data[at+1]&255)==((rgb>>>8)&255)&&(data[at+2]&255)==((rgb>>>16)&255),"full status image pixel");
    }
    check(LifecycleTest.status(base,"0x2").equals("Foreground"),"home display ready");
    LifecycleTest.request(base,"LaunchApplication",standalone);
    check(in.read()==-1,"switch closes previous stream");
   }
   check(LifecycleTest.status(base,"0x2").equals("Notrunning"),"home no longer running after switch");
   LifecycleTest.request(base,"TerminateApplication",home);
   check(LifecycleTest.status(base,"0x1").equals("Background"),"terminating inactive home preserves server");
   LifecycleTest.request(base,"LaunchApplication",home);
   LifecycleTest.request(base,"TerminateApplication",home);
   check(LifecycleTest.status(base,"0x1").equals("Notrunning"),"home termination releases shared display");
   check(LifecycleTest.request(base,"LaunchApplication",home.replace("0x2","0x3")).contains("701"),"unknown launch denied");
  }
  System.out.println("PASS: home listing filters/signatures/tamper, actual full-frame UI, launch/switch/status/termination");
 }
}
