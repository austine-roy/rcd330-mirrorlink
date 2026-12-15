package dev.mirrorlink.lab;
import java.util.*;import java.util.concurrent.atomic.AtomicBoolean;
import org.w3c.dom.*;
public final class HeadunitLauncherTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static Protocol.Reply call(Protocol p,String action,int id){return OptionalBridgesTest.call(p,action,"<AppID>0x"+Integer.toHexString(id)+"</AppID><ProfileID>0</ProfileID>");}
 public static void main(String[]args)throws Exception{
  Protocol p=new Protocol("two-apps");p.setS6AudioHome();p.setDisplay(()->"VNC://127.0.0.1:5900");
  AtomicBoolean enabled=new AtomicBoolean(false),allow=new AtomicBoolean(true);List<Integer> requests=new ArrayList<>();
  p.setHeadunitLauncher(enabled::get,id->{requests.add(id);return allow.get();});
  check(!HomeEntryTest.listing(p,"").contains("<name>Phone screen</name>"),"default unchanged");
  long capture=PhoneFrames.begin();PhoneFrames.publish(capture,new int[800*480]);enabled.set(true);
  String listing=HomeEntryTest.listing(p,"");Document doc=Protocol.xml(listing);int vnc=0,rtp=0;
  NodeList protocols=doc.getElementsByTagName("protocolID");for(int i=0;i<protocols.getLength();i++){if(protocols.item(i).getTextContent().equals("VNC"))vnc++;if(protocols.item(i).getTextContent().equals("RTP"))rtp++;}
  check(vnc==2&&rtp==4,"two visible VNC apps with audio endpoints retained");
  check(listing.contains("<name>Phone screen</name>")&&listing.contains("<name>Google Maps</name>")&&!listing.contains("<appID>0x00000002</appID>"),"named choices without lab home");
  check(HomeEntryTest.listing(p,"appID=\"0x11\"").contains("Google Maps"),"Maps filter");
  check(!p.eventState(false).get("AppListUpdate").contains("0x2")&&p.eventState(false).get("AppListUpdate").endsWith("0x11"),"matching events");
  check(call(p,"LaunchApplication",17).status==200&&p.displayedAppId()==17,"Maps SOAP launch");
  check(!p.navigationCapture(),"full display never pretends verified Maps capture");
  check(call(p,"GetApplicationStatus",1).body.contains("Notrunning"),"phone shortcut distinct from Maps status");
  allow.set(false);check(call(p,"LaunchApplication",1).body.contains("704")&&p.displayedAppId()==17,"failed launch preserves selected app");
  allow.set(true);check(call(p,"LaunchApplication",1).status==200&&p.displayedAppId()==1,"phone launch callback");
  check(requests.equals(Arrays.asList(17,1,1)),"exact allowlisted requests");
  check(call(p,"LaunchApplication",2).status!=200,"hidden home cannot launch");
  PhoneFrames.end(capture);check(call(p,"LaunchApplication",17).body.contains("704"),"revoked capture cannot launch");
  enabled.set(false);MapsNavigation.select(false);
  System.out.println("HEADUNIT_TWO_APPS_PASS twoVNC/retainedRTP/filter/events/launch/failure/status/revoke/no-trust");
 }
}
