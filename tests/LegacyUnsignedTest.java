package dev.mirrorlink.lab;
import org.w3c.dom.*;
import java.net.*;
public final class LegacyUnsignedTest {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static String get(Protocol p,String filter)throws Exception{return Protocol.xml(TestScreenTest.call(p,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter>"+Protocol.escape(filter)+"</AppListingFilter>").body).getElementsByTagName("AppListing").item(0).getTextContent();}
 public static void main(String[]args)throws Exception{
  for(boolean home:new boolean[]{false,true}){
   Protocol signed=new Protocol("same"),unsigned=new Protocol("same");
   for(Protocol p:new Protocol[]{signed,unsigned}){p.setHomeListing(home);p.setDisplay(()->"VNC://127.0.0.1:5900");}
   unsigned.setUnsignedListing(true);
   for(String filter:new String[]{"*","appID=\"0x1\"","appID=\"0x2\"","protocolID=\"DAP\""}){
    Document original=Protocol.xml(get(signed,filter)),changed=Protocol.xml(get(unsigned,filter));
    NodeList sig=original.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#","Signature");
    if(sig.getLength()>0)sig.item(0).getParentNode().removeChild(sig.item(0));
    check(original.getDocumentElement().isEqualNode(changed.getDocumentElement()),"only signature removed, app metadata and namespaces preserved");
    check(changed.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#","Signature").getLength()==0,"no dummy trust material");
   }
   check(signed.description("http://127.0.0.1/").equals(unsigned.description("http://127.0.0.1/")),"descriptor version unchanged");
  }
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("unsigned-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true,false,true)){
   server.start();String base="http://127.0.0.1:"+server.port();
   String xml=Protocol.xml(LifecycleTest.request(base,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter>*</AppListingFilter>")).getElementsByTagName("AppListing").item(0).getTextContent();
   check(!xml.contains("Signature")&&xml.contains("<appID>0x1"),"actual HTTP opt-in selection");
   check(!xml.contains("<appID>0x2"),"single app isolated from home experiment");
  }
  System.out.println("PASS: legacy unsigned opt-in removes only signature; default/filters/namespace/descriptor preserved, actual HTTP path");
 }
}
