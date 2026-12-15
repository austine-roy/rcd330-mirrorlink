package dev.mirrorlink.lab;
import org.w3c.dom.*;
import java.net.*;
public final class ProfileListingTest {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static void compare(String before,String after,int count)throws Exception {
  Element root=Protocol.xml(after).getDocumentElement();NodeList apps=root.getElementsByTagNameNS("*","app");
  check(apps.getLength()==count,"app count");
  check(root.getElementsByTagNameNS("*","allowedProfileIDs").getLength()==count,"one profile declaration per app");
  for(int i=0;i<count;i++)check(((Element)apps.item(i)).getElementsByTagNameNS("*","allowedProfileIDs").item(0).getTextContent().equals("0"),"only supported profile0");
  check(DummyCertificateTest.verify(after),"independent JDK signature verification");
  check(!DummyCertificateTest.verify(after.replace("<allowedProfileIDs>0</allowedProfileIDs>","<allowedProfileIDs>1</allowedProfileIDs>")),"membership tamper rejected");
  Element old=Protocol.xml(before).getDocumentElement();
  while(root.getElementsByTagNameNS("*","allowedProfileIDs").getLength()>0){Node n=root.getElementsByTagNameNS("*","allowedProfileIDs").item(0);n.getParentNode().removeChild(n);}
  Node sig=root.getElementsByTagNameNS("*","Signature").item(0);root.removeChild(sig);
  sig=old.getElementsByTagNameNS("*","Signature").item(0);old.removeChild(sig);
  check(root.isEqualNode(old),"only membership and signature differ");
 }
 public static void main(String[]args)throws Exception {
  compare(DummyAppList.XML,ProfileAppList.SERVER,1);compare(HomeAppList.BOTH,ProfileAppList.BOTH,2);compare(HomeAppList.HOME,ProfileAppList.HOME,1);
  Protocol p=new Protocol("profile-list");p.setDisplay(()->"VNC://127.0.0.1:5900");
  check(HomeEntryTest.listing(p,"").equals(DummyAppList.XML),"default unchanged");p.setProfileListing(true);
  check(HomeEntryTest.listing(p,"").equals(ProfileAppList.SERVER),"empty filter");p.setHomeListing(true);
  check(HomeEntryTest.listing(p,"*").equals(ProfileAppList.BOTH),"wildcard both");
  check(HomeEntryTest.listing(p,"appID=\"0x2\"").equals(ProfileAppList.HOME),"filtered home signed");
  check(HomeEntryTest.listing(p,"appID=\"0x1\"").equals(ProfileAppList.SERVER),"filtered server signed");
  check(HomeEntryTest.listing(p,"protocolID=\"RTP\"").equals("<appList/>"),"no unsupported audio");
  p.setUnsignedListing(true);check(!HomeEntryTest.listing(p,"").contains("<ds:Signature"),"unsigned combination");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("profile-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true,false,false,false,true)) {
   server.start();String base="http://127.0.0.1:"+server.port();
   String body=LifecycleTest.request(base,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter></AppListingFilter>");
   check(Protocol.xml(body).getElementsByTagName("AppListing").item(0).getTextContent().equals(ProfileAppList.SERVER),"actual HTTP optin");
   String launch=LifecycleTest.request(base,"LaunchApplication","<AppID>0x1</AppID><ProfileID>0</ProfileID>");
   check(Protocol.xml(launch).getElementsByTagName("AppURI").getLength()==1,"advertised profile launches");
   LifecycleTest.request(base,"TerminateApplication","<AppID>0x1</AppID><ProfileID>0</ProfileID>");
   check(LifecycleTest.status(base,"0x1").equals("Notrunning"),"termination");
  }
  System.out.println("PROFILE_LISTING_PASS signatures/tamper/subsets/default/HTTP/launch/terminate");
 }
}
