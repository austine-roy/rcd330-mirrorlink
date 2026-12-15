package dev.mirrorlink.lab;
import android.accessibilityservice.*;
import android.view.accessibility.AccessibilityEvent;
import android.graphics.Path;
import android.os.*;
/** Explicitly user-enabled gesture access; never reads windows or types keys. */
public final class UsbTouchService extends AccessibilityService {
 private static volatile UsbTouchService instance;private static volatile boolean armed;
 private final Handler main=new Handler(Looper.getMainLooper());private Path path;private long downAt;private int points,downWidth,downHeight;private boolean ignoreUntilRelease;private boolean busy;private final java.util.ArrayDeque<int[]> pending=new java.util.ArrayDeque<>();private boolean queued,overflow;
 @Override protected void onServiceConnected(){instance=this;}
 public static boolean enabled(){return instance!=null;}
 public static void arm(boolean allow){armed=allow;}
 public static boolean available(){return armed&&instance!=null&&PhoneFrames.snapshot()!=null;}
 public static void pointer(int mask,int x,int y){UsbTouchService s=instance;if(s!=null&&available())s.enqueue(mask,x,y);}
 private void enqueue(int mask,int x,int y){synchronized(pending){if(pending.size()==64){pending.clear();overflow=true;}pending.add(new int[]{mask,x,y});if(!queued){queued=true;main.post(this::drain);}}}
 private void drain(){java.util.ArrayList<int[]> batch;boolean reset;synchronized(pending){batch=new java.util.ArrayList<>(pending);pending.clear();reset=overflow;overflow=false;queued=false;}if(reset){path=null;ignoreUntilRelease=true;}for(int[] p:batch)apply(p[0],p[1],p[2]);}
 private void apply(int mask,int x,int y){
  if(!available()||(mask&~1)!=0){path=null;ignoreUntilRelease=mask!=0;return;}
  if(ignoreUntilRelease){if(mask==0)ignoreUntilRelease=false;return;}
  int[] geometry=PhoneFrames.geometry();android.graphics.Rect display=getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();
  if(geometry==null||geometry[0]!=display.width()||geometry[1]!=display.height()){path=null;ignoreUntilRelease=mask!=0;return;}
  if(path!=null&&(geometry[0]!=downWidth||geometry[1]!=downHeight)){path=null;ignoreUntilRelease=mask!=0;return;}
  float[] point=TouchMapping.map(x,y,geometry[0],geometry[1]);if(point==null){path=null;ignoreUntilRelease=mask!=0;return;}
  long now=SystemClock.uptimeMillis();
  if((mask&1)!=0){
   if(busy)return;
   if(path==null){path=new Path();path.moveTo(point[0],point[1]);downAt=now;points=1;downWidth=geometry[0];downHeight=geometry[1];}
   else if(++points<=64&&now-downAt<=3000)path.lineTo(point[0],point[1]);else{path=null;ignoreUntilRelease=true;}
  }else if(path!=null){
   path.lineTo(point[0],point[1]);GestureDescription gesture=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,Math.max(1,Math.min(1000,now-downAt)))).build();path=null;busy=true;
   try{if(!dispatchGesture(gesture,new GestureResultCallback(){@Override public void onCompleted(GestureDescription g){busy=false;}@Override public void onCancelled(GestureDescription g){busy=false;}},main))busy=false;}catch(RuntimeException denied){busy=false;}
  }
 }
 @Override public void onAccessibilityEvent(AccessibilityEvent event){}
 @Override public void onInterrupt(){path=null;armed=false;}
 @Override public void onDestroy(){if(instance==this)instance=null;armed=false;path=null;main.removeCallbacksAndMessages(null);super.onDestroy();}
}
