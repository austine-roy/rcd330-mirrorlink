package dev.mirrorlink.lab;
import java.util.concurrent.atomic.AtomicBoolean;
public final class LgBridgeTest{
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static Protocol.Reply launch(Protocol p){return OptionalBridgesTest.call(p,"LaunchApplication","<AppID>0x12</AppID><ProfileID>0</ProfileID>");}
 public static void main(String[]args)throws Exception{
  Protocol p=new Protocol("lg");p.setS6AudioHome();p.setDisplay(()->"VNC://127.0.0.1:5900");
  AtomicBoolean available=new AtomicBoolean(false),accepted=new AtomicBoolean(false);
  p.setLgBridge(available::get,id->id==18&&accepted.get());
  check(!HomeEntryTest.listing(p,"").contains("LG MirrorDrive"),"absent by default");available.set(true);
  String listing=HomeEntryTest.listing(p,"appID=\"0x12\"");
  check(listing.contains("LG MirrorDrive (bridge)")&&listing.contains("unverified")&&!listing.contains("X509Certificate"),"separate honest original-app entry");
  check(p.eventState(false).get("AppListUpdate").endsWith("0x12"),"LG event");
  check(launch(p).body.contains("704"),"capture required");
  long frame=PhoneFrames.begin();PhoneFrames.publish(frame,new int[800*480]);
  check(launch(p).body.contains("704"),"launch callback failure");accepted.set(true);
  check(launch(p).status==200&&p.displayedAppId()==18&&p.isLaunched()&&!p.navigationCapture(),"LG endpoint without navigation/trust claim");
  check(OptionalBridgesTest.call(p,"GetApplicationStatus","<AppID>0x12</AppID>").status==200,"LG status");
  check(OptionalBridgesTest.call(p,"TerminateApplication","<AppID>0x12</AppID><ProfileID>0</ProfileID>").status==200&&!p.isLaunched(),"LG stream termination");
  available.set(false);check(!HomeEntryTest.listing(p,"").contains("LG MirrorDrive")&&launch(p).status!=200,"registration revoke");PhoneFrames.end(frame);
  System.out.println("LG_BRIDGE_PASS listing/filter/events/launch/readiness/revoke/status/termination/no-certification-transfer");
 }
}
