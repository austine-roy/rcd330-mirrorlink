package dev.mirrorlink.lab;
import org.w3c.dom.*;
public final class ProfileAudioDefaultsTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static String call(Protocol p,String name,String supplied)throws Exception {
  String content="<ProfileID>0</ProfileID>"+(supplied==null?"":"<ClientProfile>"+Protocol.escape(supplied)+"</ClientProfile>");
  String soap="<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body><u:"+name+" xmlns:u=\""+Protocol.PROFILE+"\">"+content+"</u:"+name+"></s:Body></s:Envelope>";
  Protocol.Reply reply=p.control(Protocol.PROFILE,Protocol.PROFILE+"#"+name,soap);check(reply.status==200,"profile action succeeded");
  String body=reply.body;
  return Protocol.xml(body).getElementsByTagName(name.equals("SetClientProfile")?"ResultProfile":"ClientProfile").item(0).getTextContent();
 }
 static String value(String xml,String name)throws Exception {return Protocol.xml(xml).getElementsByTagNameNS("*",name).item(0).getTextContent();}
 public static void main(String[]args)throws Exception {
  String metadata=Protocol.profileMetadata("<clientProfile><clientID>PRIVATE</clientID><rtpStreaming><audioIPL>7</audioIPL><audioMPL>9600</audioMPL></rtpStreaming></clientProfile>");
  check(metadata.contains("audioIPL=nondefault audioMPL=default")&&!metadata.contains("PRIVATE")&&!metadata.contains("9600"),"bounded classification no raw identity/values");
  check(Protocol.profileMetadata("<clientProfile/>").contains("audioIPL=absent audioMPL=absent"),"missing not guessed");
  check(Protocol.profileMetadata("<clientProfile><rtpStreaming><audioIPL>secret</audioIPL><audioMPL>99999999999</audioMPL></rtpStreaming></clientProfile>").contains("audioIPL=invalid audioMPL=invalid"),"invalid text/oversize bounded");
  check(Protocol.profileMetadata("<clientProfile><rtpStreaming><audioIPL>1</audioIPL><audioIPL>2</audioIPL></rtpStreaming></clientProfile>").contains("audioIPL=duplicate"),"duplicate distinguished");
  check(Protocol.profileMetadata("<clientProfile xmlns:x='urn:extension'><x:rtpStreaming><x:audioIPL>7</x:audioIPL></x:rtpStreaming></clientProfile>").contains("audioIPL=absent"),"foreign extension not classified");
  check(Protocol.profileMetadata("<clientProfile><rtpStreaming><audioIPL><nested>4800</nested></audioIPL></rtpStreaming></clientProfile>").contains("audioIPL=invalid"),"nested value not scalar");
  Protocol p=new Protocol("audio-defaults");
  String initial="<clientProfile><clientID>lab</clientID><rtpStreaming><payloadType>98,99</payloadType><audioIPL>12</audioIPL><audioMPL>34</audioMPL></rtpStreaming><mirrorLinkVersion><majorVersion>1</majorVersion><minorVersion>1</minorVersion></mirrorLinkVersion></clientProfile>";
  String result=call(p,"SetClientProfile",initial);
  check(value(result,"audioIPL").equals("4800")&&value(result,"audioMPL").equals("9600"),"unsupported values default");
  check(value(result,"payloadType").equals("98,99")&&value(result,"clientID").equals("lab")&&value(result,"minorVersion").equals("1"),"unrelated preferences retained");
  check(call(p,"GetClientProfile",null).equals(result),"stored/get/result consistent");
  result=call(p,"SetClientProfile","<clientProfile><rtpStreaming><audioIPL>999</audioIPL></rtpStreaming></clientProfile>");
  check(value(result,"audioIPL").equals("4800")&&value(result,"audioMPL").equals("9600"),"partial merge then defaults");
  call(p,"SetClientProfile","");
  String plain="<clientProfile><clientID>plain</clientID></clientProfile>";
  check(call(p,"SetClientProfile",plain).equals(plain),"no audio capability inserted/no unrelated reserialization");
  call(p,"SetClientProfile","");
  String foreign="<clientProfile xmlns:x='urn:extension'><x:rtpStreaming><x:audioIPL>12</x:audioIPL></x:rtpStreaming></clientProfile>";
  check(call(p,"SetClientProfile",foreign).equals(foreign),"foreign extension untouched");
  call(p,"SetClientProfile","");
  String ns="<p:clientProfile xmlns:p='urn:schemas-upnp-org:tmclientprofile:clientprofile-1-0'><p:rtpStreaming><p:audioIPL>2</p:audioIPL></p:rtpStreaming></p:clientProfile>";
  check(value(call(p,"SetClientProfile",ns),"audioIPL").equals("4800"),"prefixed profile");
  System.out.println("PROFILE_AUDIO_DEFAULTS_PASS result/get/partial/preservation/namespaces/no-capability-insertion");
 }
}
