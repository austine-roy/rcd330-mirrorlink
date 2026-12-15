package dev.mirrorlink.lab;
import android.app.*;
import android.content.*;
import android.os.Bundle;
/** Public legacy intent entry: asks before ending a user-owned sharing session. */
public final class MirrorLinkTerminateActivity extends Activity {
 @Override public void onCreate(Bundle state){super.onCreate(state);
  if(!"com.mirrorlink.android.app.TERMINATE".equals(getIntent().getAction())){finish();return;}
  new AlertDialog.Builder(this).setTitle("Stop MirrorLink?").setMessage("End screen sharing, playback and the prepared USB session?")
   .setPositiveButton("Stop",(d,w)->{PhoneUsb.stop(this);AndroidAutoBridge.stop(this);stopService(new Intent(this,PhoneCaptureService.class));PhoneFrames.revoke();stopService(new Intent(this,DiscoveryService.class));stopService(new Intent(this,CarSessionService.class));finish();})
   .setNegativeButton("Cancel",(d,w)->finish()).setOnCancelListener(d->finish()).show();
 }
}
