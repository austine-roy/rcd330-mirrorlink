package dev.mirrorlink.lab;
import org.w3c.dom.*;
/** Host-side model of selected paths observed in the Desay reference; not binary emulation. */
public final class LegacyReferenceTest {
 static void check(boolean ok,String why) {if(!ok)throw new AssertionError(why);}
 static Document normalized(String wire) throws Exception {
  // ARM0x88debc replaces entities globally in this order before namespace-aware DOM parsing.
  return Protocol.xml(wire.replace("&amp;","&").replace("&lt;","<").replace("&gt;",">").replace("&quot;","\""));
 }
 static Element child(Element parent,String local) {
  for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element && local.equals(n.getLocalName()))return (Element)n;
  return null;
 }
 static Element result(Document doc) {return (Element)doc.getElementsByTagNameNS("http://schemas.xmlsoap.org/soap/envelope/","Body").item(0).getFirstChild();}
 public static void main(String[] args) throws Exception {
  for(boolean home:new boolean[]{false,true}) {
   Protocol p=new Protocol("reference-fixture");p.setHomeListing(home);p.setDisplay(()->"VNC://127.0.0.1:5900");
   String wire=TestScreenTest.call(p,"GetApplicationList","<ProfileID>0</ProfileID><AppListingFilter></AppListingFilter>").body;
   java.nio.file.Files.write(java.nio.file.Paths.get("build/reference-"+(home?"home":"default")+"-soap.xml"),wire.getBytes("UTF-8"));
   Element list=child(child(result(normalized(wire)),"AppListing"),"appList");
   check(list!=null,"normalized AppListing has nested appList");int count=0;
   for(Node n=list.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element&&"app".equals(n.getLocalName())) {
    Element app=(Element)n;count++;
    check(child(app,"appID")!=null&&child(app,"name")!=null,"app fields parsed");
    check(child(child(app,"remotingInfo"),"protocolID").getTextContent().equals("VNC"),"VNC role parsed");
    check(child(app,"iconList")!=null,"icon exists");
    check(child(app,"resourceStatus").getTextContent().equals("free"),"available resource");
   }
   check(count==(home?2:1),"signature is not treated as an app");
  }
  Protocol p=new Protocol("profile-reference");
  String profile="<clientProfile><clientID>lab-fixture</clientID><friendlyName>Reference fixture</friendlyName><manufacturer>Independent lab</manufacturer><modelName>Offline</modelName><modelNumber>1</modelNumber><iconPreference><mimetype>image/png</mimetype><width>128</width><height>128</height><depth>24</depth></iconPreference><connectivity><bluetooth><bdAddr>00:00:00:00:00:00</bdAddr><startConnection>false</startConnection></bluetooth></connectivity><rtpStreaming><payloadType>98,99</payloadType><audioIPL>4800</audioIPL><audioMPL>9600</audioMPL></rtpStreaming><contentRules><rule><ruleId>0</ruleId><ruleValue>0</ruleValue></rule></contentRules></clientProfile>";
  String body="<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><u:SetClientProfile xmlns:u='"+Protocol.PROFILE+"'><ProfileID>0</ProfileID><ClientProfile>"+Protocol.escape(profile)+"</ClientProfile></u:SetClientProfile></s:Body></s:Envelope>";
  Protocol.Reply reply=p.control(Protocol.PROFILE,Protocol.PROFILE+"#SetClientProfile",body);
  check(reply.status==200,"profile registration");
  check(Protocol.xml(reply.body).getElementsByTagName("ResultProfile").item(0).getTextContent().equals(profile),"first profile is byte-preserved, including all compared fields");
  check(child(child(result(normalized(reply.body)),"ResultProfile"),"clientProfile")!=null,"reference normalization parses ResultProfile");
  System.out.println("PASS: reference-derived entity normalization/list traversal and complete initial profile preservation; model only, not exact firmware execution");
 }
}
