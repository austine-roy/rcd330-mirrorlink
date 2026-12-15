package dev.mirrorlink.lab;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import java.nio.ByteBuffer;
/** Fresh user-consented, bounded, visual-only MediaProjection. No capture files. */
public final class PhoneCaptureService extends Service {
 private MediaProjection projection;private VirtualDisplay display;private ImageReader reader;
 private HandlerThread thread;private Handler worker;private final Handler main=new Handler(Looper.getMainLooper());
 private boolean captureScheduled;
 private long token,lastFrame;private volatile boolean closed;private int frames;
 private AudioRecord audio;private Thread audioThread;private volatile boolean audioRunning;private long audioToken;
 public static volatile String status="Phone capture off";
 @Override public int onStartCommand(Intent intent,int flags,int startId){
  if(intent==null||"stop".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
  if(projection!=null)return START_NOT_STICKY;
  Intent data=intent.getParcelableExtra("capture_data");int result=intent.getIntExtra("capture_result",0);
  boolean playback=intent.getBooleanExtra("playback_audio",false);
  intent.removeExtra("capture_data");intent.removeExtra("capture_result");
  if(result!=Activity.RESULT_OK||data==null){stopSelf();return START_NOT_STICKY;}
  try{
   NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("phone-capture","Phone screen sharing",NotificationManager.IMPORTANCE_LOW));
   PendingIntent stop=PendingIntent.getService(this,55,new Intent(this,PhoneCaptureService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
   Notification n=new Notification.Builder(this,"phone-capture").setSmallIcon(android.R.drawable.ic_menu_camera)
    .setContentTitle("Phone sharing · "+SessionLimits.label()+"").setContentText("Prepared MirrorLink USB only; optional playback audio and touch")
    .setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop sharing",stop).build()).build();
   startForeground(55,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
   thread=new HandlerThread("phone-capture");thread.start();worker=new Handler(thread.getLooper());
   projection=getSystemService(MediaProjectionManager.class).getMediaProjection(result,data);
   token=PhoneFrames.begin();
   android.graphics.Rect bounds=getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics().getBounds();PhoneFrames.setGeometry(token,bounds.width(),bounds.height());
   UsbTouchService.arm(intent.getBooleanExtra("car_touch",false));
   projection.registerCallback(new MediaProjection.Callback(){@Override public void onCapturedContentResize(int width,int height){PhoneFrames.setGeometry(token,width,height);}@Override public void onStop(){if(!closed){PhoneFrames.end(token);status="Phone capture revoked";stopSelf();}}},worker);
   reader=ImageReader.newInstance(800,480,PixelFormat.RGBA_8888,2);
   reader.setOnImageAvailableListener(r->scheduleCapture(),worker);
   display=projection.createVirtualDisplay("MirrorLink USB capture",800,480,getResources().getDisplayMetrics().densityDpi,
    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,worker);
   worker.post(new Runnable(){public void run(){if(!closed){PhoneFrames.heartbeat(token);worker.postDelayed(this,1000);}}});
   if(playback)try{startPlayback();}catch(RuntimeException error){audioRunning=false;PlaybackPcm.end(audioToken);try{if(audio!=null)audio.release();}catch(RuntimeException ignored){}DiscoveryService.record(this,"PLAYBACK_CAPTURE_UNAVAILABLE type="+error.getClass().getSimpleName());}
   status="Screen share active · "+(PlaybackPcm.active()?"playback capture active":"visual only");DiscoveryService.record(this,"PHONE_CAPTURE_STARTED width=800 height=480 limitSeconds="+SessionLimits.seconds()+" playbackRequested="+playback+"");
   main.postDelayed(new Runnable(){public void run(){if(!closed){DiscoveryService.record(PhoneCaptureService.this,"PHONE_CAPTURE_HEARTBEAT "+PhoneFrames.metadata());main.postDelayed(this,5000);}}},5000);
   if(SessionLimits.millis()>0)main.postDelayed(()->{PhoneFrames.end(token);stopSelf();},SessionLimits.millis());
  }catch(Exception e){DiscoveryService.record(this,"PHONE_CAPTURE_FAILED type="+e.getClass().getSimpleName());PhoneFrames.end(token);stopSelf();}
  return START_NOT_STICKY;
 }
 private void startPlayback(){
  if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)throw new SecurityException("Playback permission missing");
  AudioPlaybackCaptureConfiguration capture=new AudioPlaybackCaptureConfiguration.Builder(projection)
   .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
  AudioFormat format=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
  int minimum=AudioRecord.getMinBufferSize(48000,AudioFormat.CHANNEL_IN_STEREO,AudioFormat.ENCODING_PCM_16BIT);
  if(minimum<=0)throw new IllegalStateException("Unsupported playback format");
  audio=new AudioRecord.Builder().setAudioPlaybackCaptureConfig(capture).setAudioFormat(format).setBufferSizeInBytes(Math.max(minimum*2,3840)).build();
  audioToken=PlaybackPcm.begin();audio.startRecording();audioRunning=true;
  audioThread=new Thread(()->{
   try{while(audioRunning){short[] samples=new short[480];int at=0;while(audioRunning&&at<samples.length){int n=audio.read(samples,at,samples.length-at,AudioRecord.READ_BLOCKING);if(n<=0)throw new IllegalStateException("Playback read");at+=n;}if(at==samples.length)PlaybackPcm.publish(audioToken,samples);}}
   catch(RuntimeException error){if(audioRunning)DiscoveryService.record(this,"PLAYBACK_CAPTURE_FAILED type="+error.getClass().getSimpleName());}
   finally{PlaybackPcm.end(audioToken);}
  },"playback-pcm");audioThread.start();DiscoveryService.record(this,"PLAYBACK_CAPTURE_STARTED mediaOnly=true microphone=false");
 }
 private void scheduleCapture(){
  if(closed||captureScheduled)return;captureScheduled=true;
  long remaining=lastFrame==0?0:Math.max(0,100000000L-(System.nanoTime()-lastFrame));
  worker.postDelayed(()->{captureScheduled=false;if(!closed)capture(reader);},(remaining+999999L)/1000000L);
 }
 private void capture(ImageReader source){
  try(Image image=source.acquireLatestImage()){
   if(image==null||closed)return;long now=System.nanoTime();
   Image.Plane plane=image.getPlanes()[0];ByteBuffer data=plane.getBuffer();int stride=plane.getRowStride(),pixel=plane.getPixelStride();
   int[] rgb=PhoneFrames.decodeRgba(data,800,480,stride,pixel);
   if(PhoneFrames.publish(token,rgb)){lastFrame=now;if(++frames==1)DiscoveryService.record(this,"PHONE_CAPTURE_FIRST_FRAME pixels=384000");}
  }catch(Exception e){if(!closed){PhoneFrames.end(token);DiscoveryService.record(this,"PHONE_CAPTURE_FRAME_FAILED type="+e.getClass().getSimpleName());stopSelf();}}
 }
 @Override public void onDestroy(){
  closed=true;MapsNavigation.select(false);UsbTouchService.arm(false);audioRunning=false;PlaybackPcm.end(audioToken);
  try{if(audio!=null)audio.stop();}catch(RuntimeException ignored){}
  try{if(audio!=null)audio.release();}catch(RuntimeException ignored){}
  if(audioThread!=null)audioThread.interrupt();
  PhoneFrames.end(token);main.removeCallbacksAndMessages(null);
  try{if(display!=null)display.release();}catch(RuntimeException ignored){}
  try{if(reader!=null)reader.close();}catch(RuntimeException ignored){}
  try{if(projection!=null)projection.stop();}catch(RuntimeException ignored){}
  if(thread!=null)thread.quitSafely();status="Phone capture off";DiscoveryService.record(this,"PHONE_CAPTURE_STOPPED frames="+frames);super.onDestroy();
 }
 @Override public IBinder onBind(Intent intent){return null;}
}
