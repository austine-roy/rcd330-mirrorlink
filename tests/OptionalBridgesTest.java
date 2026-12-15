package dev.mirrorlink.lab;
import java.util.*;
import java.net.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
public final class OptionalBridgesTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static Protocol.Reply call(Protocol p,String action,String args){return p.control(Protocol.APP,Protocol.APP+"#"+action,"<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><u:"+action+" xmlns:u='"+Protocol.APP+"'>"+args+"</u:"+action+"></s:Body></s:Envelope>");}
 public static void main(String[]args)throws Exception {
  Protocol p=new Protocol("screen");p.setDisplay(()->"VNC://127.0.0.1:5900");p.setS6AudioHome();
  check(!HomeEntryTest.listing(p,"").contains("Android Auto"),"AA absent by default");
  check(!p.eventState(false).get("AppListUpdate").contains("0x10"),"no AA event entry");
  check(call(p,"LaunchApplication","<AppID>0x10</AppID><ProfileID>0</ProfileID>").status!=200,"removed entry cannot launch");
  AtomicBoolean aaEnabled=new AtomicBoolean(true),aaReady=new AtomicBoolean(false);
  p.setAndroidAutoBridge(aaEnabled::get,aaReady::get);
  check(HomeEntryTest.listing(p,"appID=\"0x10\"").contains("Android Auto bridge"),"AA filtered entry");
  check(p.eventState(false).get("AppListUpdate").endsWith(",0x10"),"AA event");
  String aa="<AppID>0x10</AppID><ProfileID>0</ProfileID>";
  check(call(p,"LaunchApplication",aa).body.contains("704"),"capture readiness");aaReady.set(true);
  check(call(p,"LaunchApplication",aa).status==200&&p.displayedAppId()==16,"AA endpoint");
  check(call(p,"GetApplicationStatus","<AppID>0x10</AppID>").body.contains("0x10"),"AA status");
  aaEnabled.set(false);check(!p.isLaunched(),"disabled bridge closes permission");
  check(!HomeEntryTest.listing(p,"").contains("Maps navigation bridge"),"Maps absent by default");
  long mapsOwner=PhoneFrames.begin();MapsNavigation.select(true);
  check(HomeEntryTest.listing(p,"appCategory=\"0x00050000\"").contains("Maps navigation bridge"),"navigation category filter");
  check(p.eventState(false).get("AppListUpdate").endsWith(",0x11"),"Maps event");
  String mapsArgs="<AppID>0x11</AppID><ProfileID>0</ProfileID>";
  check(call(p,"LaunchApplication",mapsArgs).body.contains("704"),"Maps waits for capture");
  PhoneFrames.publish(mapsOwner,new int[800*480]);
  check(call(p,"LaunchApplication",mapsArgs).status==200&&p.displayedAppId()==17&&p.isLaunched()&&p.navigationCapture(),"Maps real endpoint readiness");
  check(call(p,"GetApplicationStatus","<AppID>0x11</AppID>").body.contains("0x11"),"Maps status");
  check(call(p,"TerminateApplication",mapsArgs).status==200&&!p.isLaunched(),"Maps termination");
  MapsNavigation.select(false);check(!p.navigationCapture(),"Maps context revoked");check(!HomeEntryTest.listing(p,"").contains("Maps navigation bridge"),"Maps selection revoke");
  check(call(p,"LaunchApplication",mapsArgs).status!=200,"Maps disabled launch rejected");
  PhoneFrames.end(mapsOwner);
  float[] center=TouchMapping.map(400,240,1220,2712);check(Math.abs(center[0]-610)<1&&Math.abs(center[1]-1356)<1,"portrait mapping");
  check(TouchMapping.map(0,0,1220,2712)==null&&TouchMapping.map(400,0,1920,1080)==null,"letterbox taps rejected");
  check(TouchMapping.map(-1,2,800,480)==null&&TouchMapping.map(2,2,0,0)==null,"input bounds");
  long owner=PlaybackPcm.begin();short[] pcm=new short[480];for(int i=0;i<480;i+=2){pcm[i]=0x1234;pcm[i+1]=(short)-0x1234;}
  check(PlaybackPcm.publish(owner,pcm),"bounded PCM publish");PlaybackPcm.Chunk chunk=PlaybackPcm.next(-1);pcm[0]=0;
  byte[] stereo=PlaybackPcm.packet(chunk,99,7,1234,5678),mono=PlaybackPcm.packet(chunk,98,7,1234,5678);
  check(stereo.length==984&&(stereo[0]&255)==144&&(stereo[1]&255)==99&&stereo[24]==0x12&&stereo[25]==0x34,"RTP stereo big endian immutable");
  check(mono.length==504&&mono[24]==0&&mono[25]==0,"mono downmix");
  check(stereo[12]==0x38&&(stereo[13]&255)==0x8c&&stereo[15]==2,"unknown-context extension");
  PlaybackPcm.end(owner);check(PlaybackPcm.next(-1)==null&&!PlaybackPcm.publish(owner,pcm),"revoked PCM unavailable");
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  owner=PlaybackPcm.begin();PlaybackPcm.publish(owner,pcm);
  try(IdleRtpServer rtp=new IdleRtpServer(loop,m->{});DatagramSocket client=new DatagramSocket(new InetSocketAddress(loop,0))){
   URI uri=new URI(rtp.launch(5,loop));client.setSoTimeout(1000);client.send(new DatagramPacket(new byte[]{0},1,loop,uri.getPort()));DatagramPacket packet=new DatagramPacket(new byte[1200],1200);client.receive(packet);check(packet.getLength()==984,"real UDP playback packet");
  }finally{PlaybackPcm.end(owner);}
  long video=PhoneFrames.begin();PhoneFrames.publish(video,new int[800*480]);List<Integer> pointers=Collections.synchronizedList(new ArrayList<>());
  try(TestScreenServer screen=new TestScreenServer(loop,a->true,m->{})){
   screen.setFrameSource(PhoneFrames::snapshot);screen.setReferenceMode(true);screen.setPointerSink(()->true,(m,x,y)->pointers.add(m));screen.start();
   try(Socket s=new Socket(loop,screen.port())){
    DataInputStream in=TestScreenTest.handshake(s,true,true);DataOutputStream out=new DataOutputStream(s.getOutputStream());out.write(new byte[]{2,0,0,1});out.writeInt(-523);out.flush();ReferenceServerTest.extension(in,1);byte[] events=ReferenceServerTest.extension(in,3);check(events[26]==1&&events[27]==1,"single pointer capability only");
    byte[] display=new byte[14];display[0]=1;ReferenceServerTest.send(out,2,display);ReferenceServerTest.send(out,4,new byte[28]);
    out.write(new byte[]{5,1,1,(byte)144,0,(byte)240,5,0,1,(byte)144,0,(byte)240});out.flush();TestScreenTest.frame(s,in,0,0,1,1,4);check(pointers.equals(Arrays.asList(1,0)),"actual RFB pointer forwarding");
   }
  }finally{PhoneFrames.end(video);}
  System.out.println("OPTIONAL_BRIDGES_PASS optional AA filter/event/readiness/launch/status/disable; PCM packets/UDP/revoke; touch mapping/capability/RFB");
 }
}
