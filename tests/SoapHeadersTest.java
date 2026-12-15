package dev.mirrorlink.lab;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
public final class SoapHeadersTest {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static String exchange(int port,String body)throws Exception {
  try(Socket s=new Socket("127.0.0.1",port)) {
   s.setSoTimeout(3000);byte[] data=body.getBytes(StandardCharsets.UTF_8);
   String header="POST /TmClientProfile/control HTTP/1.1\r\nHost: 127.0.0.1\r\nSOAPAction: \""+Protocol.PROFILE+"#GetMaxNumProfiles\"\r\nContent-Length: "+data.length+"\r\n\r\n";
   s.getOutputStream().write(header.getBytes(StandardCharsets.US_ASCII));s.getOutputStream().write(data);s.getOutputStream().flush();
   ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[2048];for(int n;(n=s.getInputStream().read(b))!=-1;)out.write(b,0,n);
   return out.toString("UTF-8");
  }
 }
 public static void main(String[]args)throws Exception {
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  try(DiscoveryServer server=new DiscoveryServer("headers",NetworkInterface.getByInetAddress(loop),loop,0,m->{})) {
   server.start();
   String body="<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><u:GetMaxNumProfiles xmlns:u='"+Protocol.PROFILE+"'/></s:Body></s:Envelope>";
   Protocol p=new Protocol("headers");String expected=p.control(Protocol.PROFILE,Protocol.PROFILE+"#GetMaxNumProfiles",body).body;
   for(String request:new String[]{body,"<malformed"}) {
    String response=exchange(server.port(),request);int split=response.indexOf("\r\n\r\n");String headers=response.substring(0,split),xml=response.substring(split+4);
    check(headers.contains("\r\nEXT: ")&&headers.indexOf("\r\nEXT: ")==headers.lastIndexOf("\r\nEXT: "),"one empty EXT");
    check(headers.matches("(?s).*\\r\\nSERVER: [A-Za-z0-9._-]+/[A-Za-z0-9._-]+ UPnP/1.0 MirrorLinkLab/0.2.*"),"own sanitized runtime identity");
    check(headers.contains("Content-Type: text/xml; charset=utf-8"),"UTF8 content type");
    check(headers.contains("Content-Length: "+xml.getBytes(StandardCharsets.UTF_8).length+"\r\n"),"byte length");
    if(request.equals(body))check(xml.equals(expected)&&headers.startsWith("HTTP/1.1 200"),"success XML unchanged");
    else check(headers.startsWith("HTTP/1.1 500")&&xml.contains("Fault"),"fault headers too");
   }
  }
  System.out.println("SOAP_HEADERS_PASS success/fault/EXT/server/UTF8/length/body-preserved");
 }
}
