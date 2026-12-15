package dev.mirrorlink.lab;
/** In-memory, revocable capture frames. No disk persistence or Android dependencies. */
public final class PhoneFrames {
 private PhoneFrames(){}
 private static long generation,deadline,heartbeat;private static Frame latest;private static boolean active;private static long published;private static int sourceWidth,sourceHeight;
 public static final class Frame {
  private final int[] rgb;final long capturedAt;final long number;
  private Frame(int[] rgb,long now){this.rgb=rgb.clone();capturedAt=now;number=++published;}
  public int rgb(int x,int y){return rgb[y*800+x];}
 }
 static int[] decodeRgba(java.nio.ByteBuffer data,int width,int height,int rowStride,int pixelStride) {
  if(width<1||width>800||height<1||height>480||pixelStride<4||pixelStride>16||rowStride<width*pixelStride||rowStride>16384
      ||data.limit()<(long)(height-1)*rowStride+(long)(width-1)*pixelStride+4)throw new IllegalArgumentException("Capture plane bounds");
  int[] rgb=new int[width*height];
  for(int y=0;y<height;y++)for(int x=0;x<width;x++){int offset=y*rowStride+x*pixelStride;rgb[y*width+x]=((data.get(offset)&255)<<16)|((data.get(offset+1)&255)<<8)|(data.get(offset+2)&255);}
  return rgb;
 }
 public static synchronized long begin(){return begin(System.nanoTime());}
 static synchronized long begin(long now){generation++;active=true;heartbeat=Long.MIN_VALUE;latest=null;published=0;sourceWidth=sourceHeight=0;deadline=SessionLimits.deadline(now,1000000000L);return generation;}
 public static synchronized boolean publish(long token,int[] rgb){return publish(token,rgb,System.nanoTime());}
 static synchronized boolean publish(long token,int[] rgb,long now){
  if(!active||token!=generation||now>=deadline||rgb==null||rgb.length!=800*480)return false;
  latest=new Frame(rgb,now);return true;
 }
 public static synchronized void setGeometry(long owner,int width,int height){if(owner==generation&&active&&width>0&&height>0&&width<=8192&&height<=8192){sourceWidth=width;sourceHeight=height;}}
 public static synchronized int[] geometry(){return active&&sourceWidth>0?new int[]{sourceWidth,sourceHeight}:null;}
 public static synchronized void heartbeat(long owner){heartbeat(owner,System.nanoTime());}
 static synchronized void heartbeat(long owner,long now){if(active&&owner==generation)heartbeat=now;}
 public static synchronized Frame snapshot(){return snapshot(System.nanoTime());}
 static synchronized Frame snapshot(long now){return active&&now<deadline&&latest!=null&&(now-latest.capturedAt<2000000000L||(heartbeat!=Long.MIN_VALUE&&now>=heartbeat&&now-heartbeat<2000000000L))?latest:null;}
 public static synchronized void end(long token){if(token==generation){active=false;latest=null;generation++;}}
 public static synchronized String metadata(){
  long now=System.nanoTime();return "captureActive="+(active&&now<deadline)+" published="+published+" ageMs="+(latest==null?-1:Math.max(0,(now-latest.capturedAt)/1000000))+" fresh="+(snapshot(now)!=null);
 }
 public static synchronized boolean active(){return active&&System.nanoTime()<deadline;}
 public static synchronized void revoke(){active=false;latest=null;generation++;}
}
