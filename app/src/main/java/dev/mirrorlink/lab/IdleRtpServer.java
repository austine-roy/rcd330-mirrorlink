package dev.mirrorlink.lab;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;
/** Bounded no-audio RTP handshake, ETSI TS103544-3 section7.4.2. No media capture. */
public final class IdleRtpServer implements AutoCloseable {
 private final InetAddress local; private final Consumer<String> log; private final long lifetimeMs;
 private final Map<Integer,Session> sessions=new HashMap<>();private boolean closed;
 public IdleRtpServer(InetAddress local,Consumer<String> log){this(local,log,SessionLimits.millis());}
 IdleRtpServer(InetAddress local,Consumer<String> log,long lifetimeMs){this.local=local;this.log=log;this.lifetimeMs=lifetimeMs;}
 public synchronized String launch(int id,InetAddress peer)throws IOException {
  if(closed||peer==null||!(peer instanceof Inet4Address)||id<5||id>6)throw new IOException("Unsupported RTP endpoint");
  Session old=sessions.get(id);
  if(old!=null&&!old.socket.isClosed()) {
   if(!old.peer.equals(peer))throw new IOException("RTP owner mismatch");
   return old.uri();
  }
  Session session=new Session(id,peer);sessions.put(id,session);session.start();return session.uri();
 }
 public synchronized boolean active(int id){Session s=sessions.get(id);return s!=null&&!s.socket.isClosed();}
 public synchronized void terminate(int id){Session s=sessions.remove(id);if(s!=null)s.socket.close();}
 public synchronized void close(){closed=true;for(Session s:sessions.values())s.socket.close();sessions.clear();}
 static byte[] idlePacket(int payload,int sequence,int timestamp,int ssrc){
  return java.nio.ByteBuffer.allocate(12).put((byte)0x80).put((byte)(0x80|payload)).putShort((short)sequence).putInt(timestamp).putInt(ssrc).array();
 }
 private final class Session extends Thread {
  final int id;final InetAddress peer;final DatagramSocket socket;final long deadline;
  int sequence;final int timestamp,ssrc;int port=-1;
  Session(int id,InetAddress peer)throws IOException {
   super("idle-rtp-"+id);setDaemon(true);this.id=id;this.peer=peer;
   socket=new DatagramSocket(new InetSocketAddress(local,0));socket.setSoTimeout(100);
   deadline=lifetimeMs==0?Long.MAX_VALUE:System.nanoTime()+lifetimeMs*1000000;
   java.security.SecureRandom random=new java.security.SecureRandom();sequence=random.nextInt(65536);timestamp=random.nextInt();ssrc=random.nextInt();
  }
  String uri(){return "RTP://"+local.getHostAddress()+":"+socket.getLocalPort();}
  public void run(){
   log.accept("RTP_IDLE_LISTEN appID="+id+" port="+socket.getLocalPort()+" media=false");
   long last=0,lastChunk=-1,firstChunk=-1;int received=0,sent=0,media=0;
   try {
    while(!socket.isClosed()&&System.nanoTime()<deadline&&received<400) {
     byte[] bytes=new byte[2];DatagramPacket packet=new DatagramPacket(bytes,bytes.length);boolean handshake=false;
     try{socket.receive(packet);received++;handshake=packet.getLength()==1&&peer.equals(packet.getAddress())&&(port==-1||port==packet.getPort());}
     catch(SocketTimeoutException idle){}
     if(port==-1&&handshake){port=packet.getPort();socket.setSoTimeout(1);log.accept("RTP_IDLE_CLIENT appID="+id+" sameSoapPeer=true");}
     if(port==-1)continue;
     PlaybackPcm.Chunk chunk=PlaybackPcm.next(lastChunk);byte[] response=null;
     if(chunk!=null){
      if(firstChunk<0)firstChunk=chunk.number;
      response=PlaybackPcm.packet(chunk,id==5?99:98,sequence++,timestamp+(int)((chunk.number-firstChunk)*240),ssrc);lastChunk=chunk.number;
      if(++media==1)log.accept("RTP_PLAYBACK_SENT appID="+id+" payloadType="+(id==5?99:98)+" context=unknown");
     }else{
      long now=System.nanoTime();if(handshake&&(last==0||now-last>=1000000000L)){response=idlePacket(id==5?99:98,sequence++,timestamp,ssrc);last=now;}
     }
     if(response!=null){socket.send(new DatagramPacket(response,response.length,peer,port));sent++;
      if(sent==1&&media==0)log.accept("RTP_IDLE_SENT appID="+id+" payloadType="+(id==5?99:98)+" bytes=12 marker=1 audioBytes=0");}
    }
   }catch(IOException e){if(!socket.isClosed())log.accept("RTP_IDLE_ERROR appID="+id+" type="+e.getClass().getSimpleName());}
   finally{socket.close();log.accept("RTP_IDLE_END appID="+id+" replies="+sent+" mediaPackets="+media);}
  }
 }
}
