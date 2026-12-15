package dev.mirrorlink.lab;
import android.content.*;
import android.os.*;
import java.io.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
/** Fixed USB operations in a user-approved ADB-shell Shizuku service. No command-string API. */
public final class PhoneUsbService extends Binder {
 public static final String DESCRIPTOR="dev.mirrorlink.lab.PhoneUsb";
 private final Context context;private final int owner;
 public PhoneUsbService(Context context)throws Exception{this.context=context;owner=context.getPackageManager().getApplicationInfo("dev.mirrorlink.lab",0).uid;}
 private static String run(String... command)throws Exception{
  java.lang.Process p=new ProcessBuilder(command).redirectErrorStream(true).start();
  ByteArrayOutputStream out=new ByteArrayOutputStream();Thread drain=new Thread(()->{try(InputStream in=p.getInputStream()){byte[] b=new byte[1024];int n;while((n=in.read(b))!=-1){if(out.size()<16384)out.write(b,0,Math.min(n,16384-out.size()));}}catch(IOException ignored){}});drain.start();
  if(!p.waitFor(12,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("USB operation timed out");}drain.join(1000);
  if(p.exitValue()!=0)throw new IOException("USB operation failed: "+out.toString("UTF-8"));return out.toString("UTF-8");
 }
 private String helper(String type,String action)throws Exception{return run("env","CLASSPATH=/data/local/tmp/mirrorlink-phone-helper.dex","app_process","/system/bin",type,action);}
 @Override protected synchronized boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
  if(code==INTERFACE_TRANSACTION){reply.writeString(DESCRIPTOR);return true;}
  if(Binder.getCallingUid()!=owner||android.os.Process.myUid()!=2000)throw new SecurityException("Primary app and ADB-shell mode only");
  data.enforceInterface(DESCRIPTOR);
  boolean reserved=false;String stage="preflight";
  try{
   String report;
   if(code==1){
    if(!android.os.Build.DEVICE.equals("cybert"))throw new SecurityException("Primary Motorola only");
    if(!run("settings","get","global","adb_wifi_enabled").trim().equals("1"))throw new IOException("Enable Wireless debugging manually first");
    stage="state";String config=run("getprop","sys.usb.config").trim();if(config.equals("ncm,adb")){reply.writeNoException();reply.writeString("USB already prepared; Stop before starting a different session");return true;}if(!config.equals("mtp,adb"))throw new IOException("USB must be MTP+ADB before preparation");
    String eth=run("dumpsys","ethernet");if(!eth.contains("Tethered interface requests: 0"))throw new IOException("USB reservation already active");
    stage="asset";File dex=new File("/data/local/tmp/mirrorlink-phone-helper.dex");
    String apk=context.getPackageManager().getApplicationInfo("dev.mirrorlink.lab",0).sourceDir;
    if(dex.exists()&&!dex.delete())throw new IOException("Cannot replace inactive USB helper");
    try(ZipFile zip=new ZipFile(apk);InputStream in=zip.getInputStream(zip.getEntry("assets/usb-helper.dex"));OutputStream out=new FileOutputStream(dex)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
    stage="session";if(!helper("AppReservation","car-status").contains("CAR_ACTIVE=true"))throw new IOException("Start the visible session first");
    dex.setReadable(true,false);dex.setWritable(false,false);
    // Resolve readiness with the freshly extracted helper; this is also the callback owner reservation.
    stage="reserve";reserved=true;report=helper("AppReservation","reserve");
    new File("/data/local/tmp/mirrorlink-ncm.stop").delete();
    stage="launch";new ProcessBuilder("setsid","nohup","env","CLASSPATH="+dex.getPath(),"app_process","/system/bin","TetheringProbe","car","mirrorlink-ip")
      .redirectInput(new File("/dev/null")).redirectErrorStream(true).redirectOutput(new File("/data/local/tmp/mirrorlink-ncm.log")).start();
    report="USB helper started; waiting for local-only link. "+report;
   }else if(code==2){
    new File("/data/local/tmp/mirrorlink-ncm.stop").createNewFile();
    helper("TetheringProbe","stop");helper("AppReservation","release");run("svc","usb","setFunctions","mtp");report="USB stop requested; MTP restored";
   }else if(code==3||code==4||code==5){
    stage="shortcut";
    if(!android.os.Build.DEVICE.equals("cybert"))throw new SecurityException("Primary Motorola only");
    if(!helper("AppReservation","car-status").contains("CAR_ACTIVE=true"))throw new IOException("No active car session");
    String launched=code==5?run("am","start","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-p","com.lge.mirrordrive"):code==3?run("am","start","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-p","com.google.android.apps.maps"):run("am","start","-a","android.intent.action.MAIN","-c","android.intent.category.HOME");
    if(launched.contains("Error:")||launched.contains("Exception")||launched.contains("Permission Denial"))throw new IOException("App launch failed");
    report="LAUNCH_OK";
   }else return super.onTransact(code,data,reply,flags);
   reply.writeNoException();reply.writeString(report);
  }catch(Exception e){if(reserved){try{helper("TetheringProbe","stop");}catch(Exception ignored){}try{helper("AppReservation","release");}catch(Exception ignored){}try{run("svc","usb","setFunctions","mtp");}catch(Exception ignored){}}reply.writeException(new IllegalStateException("USB_STAGE_"+stage+": "+e.getClass().getSimpleName(),e));}
  return true;
 }
}
