package dev.mirrorlink.lab;
import org.w3c.dom.*;
import java.net.*;
public final class UnqualifiedListingTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static void semantic(Node old,Node fresh) {
  check(old.getNodeType()==fresh.getNodeType(),"node type");
  if(old instanceof Element) {
   Element a=(Element)old,b=(Element)fresh;check(a.getLocalName().equals(b.getLocalName()),"element name");
   check(b.getNamespaceURI()==null,"app elements unqualified");
   // Base app fixture has no non-namespace attributes.
   for(int i=0;i<b.getAttributes().getLength();i++)check(b.getAttributes().item(i).getNamespaceURI()!=null,"no new attributes");
  } else check(java.util.Objects.equals(old.getNodeValue(),fresh.getNodeValue()),"content unchanged");
  check(old.getChildNodes().getLength()==fresh.getChildNodes().getLength(),"same children");
  for(int i=0;i<old.getChildNodes().getLength();i++)semantic(old.getChildNodes().item(i),fresh.getChildNodes().item(i));
 }
 public static void main(String[]args)throws Exception {
  check(DummyCertificateTest.verify(UnqualifiedAppList.XML),"independent JDK signature verifies");
  check(!DummyCertificateTest.verify(UnqualifiedAppList.XML.replace("<allowedProfileIDs>0</allowedProfileIDs>","<allowedProfileIDs>1</allowedProfileIDs>")),"tamper rejected");
  Element old=Protocol.xml(ProfileAppList.SERVER).getDocumentElement(),fresh=Protocol.xml(UnqualifiedAppList.XML).getDocumentElement();
  check(fresh.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#","Signature").getLength()==1,"XMLDSig namespace retained");
  old.removeChild(old.getElementsByTagNameNS("*","Signature").item(0));fresh.removeChild(fresh.getElementsByTagNameNS("*","Signature").item(0));semantic(old,fresh);
  Protocol p=new Protocol("ns");p.setDisplay(()->"VNC://127.0.0.1:5900");p.setProfileListing(true);
  String desc=p.description("http://127.0.0.1/");check(HomeEntryTest.listing(p,"").equals(ProfileAppList.SERVER),"default unchanged");p.setUnqualifiedListing(true);
  for(String filter:new String[]{"","*","protocolID=\"VNC\"","appID=\"0x1\""})check(HomeEntryTest.listing(p,filter).equals(UnqualifiedAppList.XML),"supported filter same signed fixture");
  check(HomeEntryTest.listing(p,"appID=\"0x2\"").equals("<appList/>"),"home absent");check(HomeEntryTest.listing(p,"protocolID=\"RTP\"").equals("<appList/>"),"no audio");check(p.description("http://127.0.0.1/").equals(desc),"descriptor unchanged");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("ns-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true,false,false,false,true,true)) {
   server.start();String base="http://127.0.0.1:"+server.port();
   String xml=LifecycleTest.request(base,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter></AppListingFilter>");
   check(Protocol.xml(xml).getElementsByTagName("AppListing").item(0).getTextContent().equals(UnqualifiedAppList.XML),"HTTP fixture exact");
   String launch=LifecycleTest.request(base,"LaunchApplication","<AppID>0x1</AppID><ProfileID>0</ProfileID>");URI uri=new URI(Protocol.xml(launch).getElementsByTagName("AppURI").item(0).getTextContent());
   try(Socket viewer=new Socket(uri.getHost(),uri.getPort())) {java.io.DataInputStream in=TestScreenTest.handshake(viewer);check(TestScreenTest.frame(viewer,in,0,0,800,480,4).length==1536000,"real full frame");}
   LifecycleTest.request(base,"TerminateApplication","<AppID>0x1</AppID><ProfileID>0</ProfileID>");
   check(LifecycleTest.status(base,"0x1").equals("Notrunning"),"termination");
  }
  try {new DiscoveryServer("bad",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true,true,false,false,true,true);throw new AssertionError("mixed variant accepted");}catch(IllegalArgumentException expected){}
  System.out.println("UNQUALIFIED_LISTING_PASS independent-signature/tamper/namespace-only/default/filter/HTTP/launch/fullframe/termination");
 }
}
