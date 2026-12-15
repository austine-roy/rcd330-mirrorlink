package dev.mirrorlink.lab;
import org.w3c.dom.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class CertifiedListTest {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static final String ACTION="GetCertifiedApplicationsList";
 static String soap(String args){return "<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><u:"+ACTION+" xmlns:u='"+Protocol.APP+"'>"+args+"</u:"+ACTION+"></s:Body></s:Envelope>";}
 static Protocol.Reply call(Protocol p,String args){return p.control(Protocol.APP,Protocol.APP+"#"+ACTION,soap(args));}
 static void empty(String body)throws Exception {Document d=Protocol.xml(body);NodeList n=d.getElementsByTagName("CertifiedAppList");check(n.getLength()==1&&n.item(0).getTextContent().isEmpty(),"honest empty result");check(d.getElementsByTagNameNS(Protocol.APP,ACTION+"Response").getLength()==1,"correct response namespace/action");}
 static String request(int port,String args,boolean chunked)throws Exception {
  byte[] data=soap(args).getBytes(StandardCharsets.UTF_8);
  try(Socket s=new Socket("127.0.0.1",port)) {
   s.setSoTimeout(3000);OutputStream out=s.getOutputStream();String head="POST /TmApplicationServer/control HTTP/1.1\r\nHost: 127.0.0.1\r\nSOAPAction: \""+Protocol.APP+"#"+ACTION+"\"\r\n"+(chunked?"Transfer-Encoding: chunked":"Content-Length: "+data.length)+"\r\n\r\n";
   out.write(head.getBytes(StandardCharsets.US_ASCII));
   if(chunked){out.write((Integer.toHexString(data.length)+"\r\n").getBytes(StandardCharsets.US_ASCII));out.write(data);out.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));}else out.write(data);out.flush();
   ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[2048];for(int n;(n=s.getInputStream().read(buf))!=-1;)b.write(buf,0,n);return b.toString("UTF-8");
  }
 }
 public static void main(String[]args)throws Exception {
  for(boolean reference:new boolean[]{false,true}) {
   Protocol p=new Protocol("cert");p.setDisplay(()->"VNC://127.0.0.1:5900");if(reference)p.setReferenceMode();
   List<String> logs=new ArrayList<>();p.setDiagnostics(logs::add);
   String before=HomeEntryTest.listing(p,"");Map<String,String> events=p.eventState(false),profileEvents=p.eventState(true);
   for(String filter:new String[]{"","*","restricted=\"PRIVATE\"","unknown=&<>","x"}) {
    Protocol.Reply r=call(p,"<AppCertFilter>"+Protocol.escape(filter)+"</AppCertFilter><ProfileID>0</ProfileID>");check(r.status==200,"supported query");empty(r.body);
   }
   check(HomeEntryTest.listing(p,"").equals(before)&&p.eventState(false).equals(events)&&p.eventState(true).equals(profileEvents),"query has no state/list effects");
   check(logs.stream().noneMatch(x->x.contains("PRIVATE")),"no raw filter logged");
   for(String bad:new String[]{"<ProfileID>0</ProfileID>","<AppCertFilter/>","<AppCertFilter/><ProfileID>1</ProfileID>","<AppCertFilter/><ProfileID>0</ProfileID><ProfileID>0</ProfileID>","<AppCertFilter/><AppCertFilter/>","<AppCertFilter><x/></AppCertFilter><ProfileID>0</ProfileID>","<x:AppCertFilter xmlns:x='urn:foreign'/><ProfileID>0</ProfileID>"})check(call(p,bad).status==500,"invalid args fault");
   check(call(p,"<AppCertFilter>"+String.join("",Collections.nCopies(4097,"x"))+"</AppCertFilter><ProfileID>0</ProfileID>").status==500,"filter bound");
   check(p.control(Protocol.PROFILE,Protocol.PROFILE+"#"+ACTION,soap("<AppCertFilter/><ProfileID>0</ProfileID>")).status==500,"wrong service");
   check(p.scpd(false).contains("<name>GetCertifiedApplicationsList</name>")&&!p.scpd(true).contains("<name>GetCertifiedApplicationsList</name>"),"correct service advertises action");
  }
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("cert-http",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true)) {
   server.enableReferenceMode();server.start();
   for(boolean chunked:new boolean[]{false,true}) {
    String r=request(server.port(),"<AppCertFilter>*</AppCertFilter><ProfileID>0</ProfileID>",chunked);
    check(r.startsWith("HTTP/1.1 200")&&r.contains("\r\nEXT: "),"HTTP/header contract");empty(r.substring(r.indexOf("\r\n\r\n")+4));
   }
   check(request(server.port(),"<AppCertFilter/>",true).startsWith("HTTP/1.1 500"),"chunked invalid arguments");
  }
  System.out.println("CERTIFIED_LIST_PASS empty/no-trust/state/default/reference/SCPD/validation/normal+chunked-HTTP");
 }
}
