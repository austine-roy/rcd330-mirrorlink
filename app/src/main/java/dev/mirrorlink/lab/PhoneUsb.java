package dev.mirrorlink.lab;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.widget.Toast;
import rikka.shizuku.Shizuku;
/** Only explicit user actions request Shizuku access or start local-only USB. */
public final class PhoneUsb {
 private static volatile IBinder service;private static volatile boolean binding,busy;
 public static volatile String status="USB not prepared";
 private static final Handler main=new Handler(Looper.getMainLooper());
 private static final ServiceConnection connection=new ServiceConnection(){
  public void onServiceConnected(ComponentName n,IBinder binder){service=binder;binding=false;}
  public void onServiceDisconnected(ComponentName n){service=null;binding=false;}
  public void onBindingDied(ComponentName n){service=null;binding=false;}
  public void onNullBinding(ComponentName n){service=null;binding=false;}
 };
 private PhoneUsb(){}
 public static boolean ready(){try{return Shizuku.pingBinder()&&Shizuku.getUid()==2000&&Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED;}catch(RuntimeException e){return false;}}
 public static void setup(Activity app){
  if(!Shizuku.pingBinder()){Intent i=app.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");if(i!=null)app.startActivity(i);else Toast.makeText(app,"Install and start Shizuku with Wireless debugging",Toast.LENGTH_LONG).show();return;}
  if(Shizuku.getUid()!=2000){Toast.makeText(app,"Use Shizuku Wireless debugging mode; root mode is not supported",Toast.LENGTH_LONG).show();return;}
  if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED){Shizuku.requestPermission(63);return;}
  bind(app);Toast.makeText(app,"Shizuku authorized. Use Prepare USB after starting a session.",Toast.LENGTH_LONG).show();
 }
 private static int helperVersion(Context app){try{return (int)(app.getPackageManager().getPackageInfo(app.getPackageName(),0).lastUpdateTime&0x7fffffff);}catch(PackageManager.NameNotFoundException e){throw new IllegalStateException(e);}}
 private static void bind(Context app){if(service==null&&!binding){binding=true;try{Shizuku.bindUserService(new Shizuku.UserServiceArgs(new ComponentName(app,PhoneUsbService.class)).daemon(false).processNameSuffix("usb-shell").version(helperVersion(app)),connection);}catch(RuntimeException e){binding=false;throw e;}}}
 public static boolean preflight(Activity app){
  android.net.wifi.WifiManager wifi=app.getSystemService(android.net.wifi.WifiManager.class);
  if(wifi==null||!wifi.isWifiEnabled()){status="Wi-Fi is off; enable Wi-Fi and Wireless debugging";Toast.makeText(app,"Enable Wi-Fi and Wireless debugging before preparing USB",Toast.LENGTH_LONG).show();return false;}
  try{if(android.provider.Settings.Global.getInt(app.getContentResolver(),"adb_wifi_enabled",0)!=1){status="Wireless debugging is off";Toast.makeText(app,"Enable Wireless debugging before preparing USB",Toast.LENGTH_LONG).show();return false;}}catch(SecurityException unreadable){/* Shell helper checks this again before mutation. */}
  return true;
 }
 public static void prepare(Activity app){if(!ready()){setup(app);return;}if(busy)return;busy=true;status="Connecting to USB shell…";
  try{bind(app);}catch(RuntimeException e){busy=false;status="USB helper bind failed; retry setup";Toast.makeText(app,"USB helper bind failed",Toast.LENGTH_LONG).show();return;}
  new Thread(()->{try{
   for(int i=0;i<50&&service==null;i++)Thread.sleep(100);
   String result=call(1);status="Helper started; waiting for local USB link";DiscoveryService.record(app,"PHONE_USB_START "+result);main.post(()->Toast.makeText(app,result,Toast.LENGTH_LONG).show());
  }catch(Exception e){binding=false;service=null;String message=e.getMessage();status="USB preparation failed: "+(message==null?e.getClass().getSimpleName():message);DiscoveryService.record(app,"PHONE_USB_FAILED type="+e.getClass().getSimpleName()+" stage="+safeStage(message));main.post(()->{Toast.makeText(app,"USB preparation failed: "+e.getMessage(),Toast.LENGTH_LONG).show();});}finally{busy=false;}},"phone-usb-start").start();
 }
 public static boolean launchShortcut(Context app,int id){
  if((id!=1&&id!=17&&id!=18)||!CarSessionService.active||!PhoneFrames.active()||MapsNavigation.available()||!ready())return false;
  try{String result=call(id==18?5:id==17?3:4);DiscoveryService.record(app,"HEADUNIT_LAUNCH_RESULT appId="+id+" accepted="+result.equals("LAUNCH_OK"));return result.equals("LAUNCH_OK");}
  catch(Exception unavailable){DiscoveryService.record(app,"HEADUNIT_LAUNCH_FAILED appId="+id+" type="+unavailable.getClass().getSimpleName());return false;}
 }
 private static String call(int code)throws Exception{
  IBinder remote=service;if(remote==null)throw new IllegalStateException("USB shell not connected; tap setup again");Parcel in=Parcel.obtain(),out=Parcel.obtain();
  try{in.writeInterfaceToken(PhoneUsbService.DESCRIPTOR);if(!remote.transact(code,in,out,0))throw new IllegalStateException("USB shell unavailable");out.readException();return out.readString();}finally{in.recycle();out.recycle();}
 }
 private static String safeStage(String message){if(message!=null)for(String stage:new String[]{"preflight","state","asset","session","reserve","launch"})if(message.startsWith("USB_STAGE_"+stage+":"))return stage;return "bind-or-unknown";}
 public static void stop(Context app){status="USB stopped";if(service==null)return;new Thread(()->{try{DiscoveryService.record(app,"PHONE_USB_STOP "+call(2));}catch(Exception e){DiscoveryService.record(app,"PHONE_USB_STOP_FAILED type="+e.getClass().getSimpleName());}},"phone-usb-stop").start();}
}
