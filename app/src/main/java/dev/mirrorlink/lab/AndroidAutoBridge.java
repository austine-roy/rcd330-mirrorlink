package dev.mirrorlink.lab;
import android.content.*;
/** Optional, explicit foreground receiver bridge. Google headunit server stays user-controlled. */
public final class AndroidAutoBridge {
 private static volatile boolean enabled;
 public static boolean available(){return enabled;}
 public static boolean ready(){return enabled&&PhoneFrames.snapshot()!=null;}
 public static void open(Context context){
  Intent intent=new Intent("com.andrerinas.openheadunit.ACTION_START_SELF_MODE").setComponent(new ComponentName("com.andrerinas.headunitrevived","com.andrerinas.openheadunit.main.AutomationActivity"));
  context.startActivity(intent);enabled=true;
 }
 public static void stop(Context context){if(!enabled)return;enabled=false;context.sendBroadcast(new Intent("com.andrerinas.openheadunit.ACTION_STOP_SERVICE").setComponent(new ComponentName("com.andrerinas.headunitrevived","com.andrerinas.openheadunit.automation.AutomationReceiver")));}
}
