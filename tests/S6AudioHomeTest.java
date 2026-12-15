package dev.mirrorlink.lab;
import org.w3c.dom.*;
import java.nio.file.*;
import java.util.*;
import java.net.*;
public final class S6AudioHomeTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static String field(Element e,String name){NodeList n=e.getElementsByTagName(name);return n.getLength()==0?"":n.item(0).getTextContent();}
 static List<Element> apps(String xml)throws Exception {NodeList nodes=Protocol.xml(xml).getElementsByTagName("app");List<Element> list=new ArrayList<>();for(int i=0;i<nodes.getLength();i++)list.add((Element)nodes.item(i));return list;}
 static void equivalent(Node a,Node b) {
  check(a.getNodeName().equals(b.getNodeName()),"node name");
  if(a.getNodeName().equals("description")||a.getNodeName().equals("url"))return;
  List<Node> aa=new ArrayList<>(),bb=new ArrayList<>();
  for(Node n=a.getFirstChild();n!=null;n=n.getNextSibling())aa.add(n);
  for(Node n=b.getFirstChild();n!=null;n=n.getNextSibling())bb.add(n);
  // Android adapter may append a lab description where upstream has none.
  aa.removeIf(n->n.getNodeName().equals("description"));bb.removeIf(n->n.getNodeName().equals("description"));
  check(aa.size()==bb.size(),"children "+a.getNodeName());
  if(a.getNodeType()==Node.TEXT_NODE)check(a.getNodeValue().equals(b.getNodeValue()),"wire value");
  for(int i=0;i<aa.size();i++)equivalent(aa.get(i),bb.get(i));
 }
 public static void main(String[]args)throws Exception {
  List<Element> fixture=apps(new String(Files.readAllBytes(Paths.get("tests/fixtures/s6-audio-home-upstream.xml")),"UTF-8"));
  Protocol p=new Protocol("s6");p.setDisplay(()->"VNC://127.0.0.1:5900");p.setS6AudioHome();
  String listing=HomeEntryTest.listing(p,"");List<Element> actual=apps(listing);check(actual.size()==6,"six apps");
  for(int i=0;i<6;i++)equivalent(fixture.get(i),actual.get(i));
  check(!listing.contains("Signature")&&!listing.contains("<appCertificateURL>")&&!listing.contains("<protocolID>DAP"),"no certificate or DAP");
  for(Element e:actual)check(field(e,"allowedProfileIDs").equals("0"),"all profile0");
  check(apps(HomeEntryTest.listing(p,"remotingInfo@protocolID=\"RTP\"")).size()==4,"RTP filter");
  check(apps(HomeEntryTest.listing(p,"protocolID=\"VNC\"")).size()==2,"VNC filter");
  check(apps(HomeEntryTest.listing(p,"appID=\"0x5\"")).size()==1,"normalized ID filter");
  check(apps(HomeEntryTest.listing(p,"appInfo@appCategory=\"0xF0000002\"")).size()==2,"client categories");
  check(apps(HomeEntryTest.listing(p,"protocolID=\"DAP\"")).isEmpty(),"DAP absent");
  check(apps(HomeEntryTest.listing(p,"protocolID=\"*\"")).size()==6,"wildcard");
  check(!p.description("http://127.0.0.1/").contains("X_mirrorLinkVersion"),"legacy descriptor");
  CertifiedListTest.empty(CertifiedListTest.call(p,"<AppCertFilter/><ProfileID>0</ProfileID>").body);
  Protocol normal=new Protocol("normal");normal.setDisplay(()->"VNC://127.0.0.1:5900");normal.setReferenceMode();check(HomeEntryTest.listing(normal,"").equals(ReferenceAppList.BOTH),"reference unchanged");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("s6-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true)) {
   server.enableS6AudioHome();server.start();String base="http://127.0.0.1:"+server.port();
   String soap=LifecycleTest.request(base,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter/>");
   check(apps(Protocol.xml(soap).getElementsByTagName("AppListing").item(0).getTextContent()).size()==6,"actual HTTP listing");
   byte[] icon;try(java.io.InputStream in=new URL(base+"/icons/static-test-v1.png").openStream()){java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] b=new byte[1024];for(int n;(n=in.read(b))!=-1;)out.write(b,0,n);icon=out.toByteArray();}
   check(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(icon)).getWidth()==128,"real icon");
   for(int id=7;id<=8;id++) {
    String r=LifecycleTest.request(base,"LaunchApplication","<AppID>0x"+id+"</AppID><ProfileID>0</ProfileID>");check(r.contains("704")&&!r.contains("<AppURI>"),"RTP unavailable without fake URI");
   }
   IdleRtpTest.checkHttp(base,5,99);
   IdleRtpTest.checkHttp(base,6,98);
   String launch=LifecycleTest.request(base,"LaunchApplication","<AppID>0x2</AppID><ProfileID>0</ProfileID>");
   URI uri=new URI(Protocol.xml(launch).getElementsByTagName("AppURI").item(0).getTextContent());
   try(Socket s=new Socket(uri.getHost(),uri.getPort())) {
    java.io.DataInputStream in=TestScreenTest.handshake(s,true);
    check(TestScreenTest.frame(s,in,0,0,800,480,4).length==1536000,"full generated frame");
    check(LifecycleTest.status(base,"0x2").equals("Foreground"),"VNC launch works");
   }
   CertifiedListTest.empty(CertifiedListTest.request(server.port(),"<AppCertFilter/><ProfileID>0</ProfileID>",true).split("\r\n\r\n",2)[1]);
  }
  System.out.println("S6_AUDIO_HOME_PASS upstream-fields/six-entries/filters/icon/VNC/RTP-unavailable/cert-empty/default-unchanged");
 }
}
