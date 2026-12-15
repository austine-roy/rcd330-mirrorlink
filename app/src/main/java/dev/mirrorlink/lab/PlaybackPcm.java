package dev.mirrorlink.lab;
import java.util.*;
import java.nio.*;
/** Bounded in-memory playback PCM; no microphone, files or source identity. */
public final class PlaybackPcm {
 private PlaybackPcm(){}
 private static long token,sequence,deadline;private static boolean active;private static final ArrayDeque<Chunk> chunks=new ArrayDeque<>();
 public static final class Chunk {
  final long number,at;private final short[] samples;
  Chunk(short[] data){number=++sequence;at=System.nanoTime();samples=data.clone();}
 }
 public static synchronized long begin(){token++;active=true;deadline=SessionLimits.deadline(System.nanoTime(),1000000000L);chunks.clear();return token;}
 public static synchronized boolean publish(long owner,short[] samples){
  if(owner!=token||!active||System.nanoTime()>=deadline||samples.length!=480)return false;
  if(chunks.size()==20)chunks.removeFirst();chunks.addLast(new Chunk(samples));return true;
 }
 public static synchronized Chunk next(long after){
  long now=System.nanoTime();if(!active||now>=deadline)return null;
  for(Chunk c:chunks)if(c.number>after&&now-c.at<200000000L)return c;return null;
 }
 public static synchronized void end(long owner){if(owner==token){active=false;chunks.clear();token++;}}
 public static synchronized boolean active(){return active&&System.nanoTime()<deadline;}
 public static byte[] packet(Chunk c,int payload,int seq,int timestamp,int ssrc){
  if(payload!=98&&payload!=99)throw new IllegalArgumentException("payload");
  ByteBuffer out=ByteBuffer.allocate(24+(payload==99?960:480));
  out.put((byte)0x90).put((byte)payload).putShort((short)seq).putInt(timestamp).putInt(ssrc);
  out.putShort((short)0x388c).putShort((short)2).putInt(0).putInt(0); // Unknown source/category, not certified.
  for(int i=0;i<480;i+=2){if(payload==99)out.putShort(c.samples[i]).putShort(c.samples[i+1]);else out.putShort((short)(((int)c.samples[i]+c.samples[i+1])/2));}
  return out.array();
 }
}
