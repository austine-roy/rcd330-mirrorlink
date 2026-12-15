package dev.mirrorlink.lab;
import org.w3c.dom.*;
import java.net.*;
import java.io.*;
public final class LegacyVersionTest {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[]args)throws Exception{
  Protocol a=new Protocol("same"),b=new Protocol("same");b.setImplicitLegacyVersion(true);
  for(Protocol p:new Protocol[]{a,b}){p.setUnsignedListing(true);p.setDisplay(()->"VNC://127.0.0.1:5900");}
  Document explicit=Protocol.xml(a.description("http://127.0.0.1/")),legacy=Protocol.xml(b.description("http://127.0.0.1/"));
  Node extension=explicit.getElementsByTagNameNS("urn:schemas-carconnectivity-org:ml-1-1","X_mirrorLinkVersion").item(0);check(extension!=null,"default explicit version remains");extension.getParentNode().removeChild(extension);
  check(explicit.getDocumentElement().isEqualNode(legacy.getDocumentElement()),"only version extension removed");
  String list="<ProfileID>0</ProfileID><AppListingFilter>*</AppListingFilter>";
  check(TestScreenTest.call(a,"GetApplicationList",list).body.equals(TestScreenTest.call(b,"GetApplicationList",list).body),"unsigned listing unchanged from previous experiment");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("legacy-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true,false,true,true)){
   server.start();String base="http://127.0.0.1:"+server.port();
   ByteArrayOutputStream data=new ByteArrayOutputStream();
   try(InputStream in=new URL(base+"/tmserverdevice.xml").openStream()){byte[] buf=new byte[1024];for(int n;(n=in.read(buf))!=-1;)data.write(buf,0,n);}
   check(!data.toString("UTF-8").contains("X_mirrorLinkVersion"),"actual HTTP legacy selection");
   check(LifecycleTest.request(base,"LaunchApplication","<AppID>0x1</AppID><ProfileID>0</ProfileID>").contains("VNC://"),"launch still works");
  }
  System.out.println("PASS: implicit legacy version opt-in changes only descriptor extension, default/list/HTTP/launch preserved");
 }
}
