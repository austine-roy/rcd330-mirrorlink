package dev.mirrorlink.lab;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.graphics.Color;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;

public final class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status, log;
    private boolean carRequested;
    private boolean startUsbAfterCapture,openAutoAfterCapture;
    private boolean mapsCaptureRequested,openMapsAfterCapture;
    private boolean homeRequested;
    private boolean profileRequested;
    private boolean unqualifiedRequested;
    private boolean referenceRequested;
    private boolean s6Requested;
    private boolean captureAudioRequested,captureTouchRequested;
    private boolean unsignedRequested;
    private boolean legacyVersionRequested;
    private Spinner interfaces;
    private boolean updatingDuration;
    private String lastRenderedLog="",lastRenderedStatus="";
    private final List<String> names = new ArrayList<>();
    private final Runnable refreshLog = new Runnable() { public void run() { renderLog(); handler.postDelayed(this, 1500); } };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(!CarSessionService.active&&!PhoneFrames.active())SessionLimits.select(getSharedPreferences("controls",0).getBoolean("continuous",true));
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(20),dp(24),dp(20),dp(24));
        layout.setBackgroundColor(Color.rgb(13,20,30));
        layout.addView(label("MirrorLink",30));
        layout.addView(label("Phone screen • Playback audio",15));
        status=label("Ready",16);layout.addView(status);
        Switch duration=new Switch(this);duration.setText("Until I stop");duration.setTextColor(Color.WHITE);duration.setChecked(SessionLimits.seconds()==0);layout.addView(duration);
        duration.setOnCheckedChangeListener((v,on)->{
            if(updatingDuration)return;
            if(CarSessionService.active||PhoneFrames.active()) {duration.setChecked(SessionLimits.seconds()==0);Toast.makeText(this,"Stop the current session before changing duration",Toast.LENGTH_SHORT).show();return;}
            SessionLimits.select(on);getSharedPreferences("controls",0).edit().putBoolean("continuous",on).apply();
        });
        layout.addView(label("Turn this off for a 3-minute test. Android always asks before sharing your screen.",14));
        Switch galaxyIdentity=new Switch(this);galaxyIdentity.setText("Advertise as Samsung Galaxy S6");galaxyIdentity.setTextColor(Color.WHITE);
        galaxyIdentity.setChecked(getSharedPreferences("controls",0).getBoolean("galaxy_s6_identity",false));layout.addView(galaxyIdentity);
        galaxyIdentity.setOnCheckedChangeListener((v,on)->{
            if(CarSessionService.active){galaxyIdentity.setChecked(getSharedPreferences("controls",0).getBoolean("galaxy_s6_identity",false));Toast.makeText(this,"Stop the session before changing identity",Toast.LENGTH_SHORT).show();return;}
            getSharedPreferences("controls",0).edit().putBoolean("galaxy_s6_identity",on).apply();
        });
        layout.addView(label("Compatibility experiment: advertised name/model only; no Samsung certification.",14));
        Switch twoApps=new Switch(this);twoApps.setText("Head unit: Phone screen + Google Maps");twoApps.setTextColor(Color.WHITE);
        twoApps.setChecked(getSharedPreferences("controls",0).getBoolean("headunit_two_apps",false));layout.addView(twoApps);
        twoApps.setOnCheckedChangeListener((v,on)->{
            if(CarSessionService.active||PhoneFrames.active()){twoApps.setChecked(getSharedPreferences("controls",0).getBoolean("headunit_two_apps",false));Toast.makeText(this,"Stop before changing head-unit apps",Toast.LENGTH_LONG).show();return;}
            if(on&&getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps")==null){twoApps.setChecked(false);Toast.makeText(this,"Install Google Maps first",Toast.LENGTH_LONG).show();return;}
            getSharedPreferences("controls",0).edit().putBoolean("headunit_two_apps",on).apply();
        });
        layout.addView(label("With this switch on, use Start MirrorLink and approve Entire screen. Head-unit Phone screen opens Home; Google Maps opens Maps through your authorized Shizuku service. Audio endpoints remain available. No driving approval is added.",14));
        Switch lgBridge=new Switch(this);lgBridge.setText("Add original LG MirrorDrive to head unit");lgBridge.setTextColor(Color.WHITE);
        lgBridge.setChecked(getSharedPreferences("controls",0).getBoolean("lg_bridge",false));layout.addView(lgBridge);
        lgBridge.setOnCheckedChangeListener((v,on)->{
            if(CarSessionService.active||PhoneFrames.active()){lgBridge.setChecked(getSharedPreferences("controls",0).getBoolean("lg_bridge",false));Toast.makeText(this,"Stop before registering LG MirrorDrive",Toast.LENGTH_LONG).show();return;}
            if(on&&!InstalledLgApp.register(this)){lgBridge.setChecked(false);Toast.makeText(this,"Original reviewed LG app or certificate unavailable",Toast.LENGTH_LONG).show();return;}
            getSharedPreferences("controls",0).edit().putBoolean("lg_bridge",on).apply();
        });
        layout.addView(label("Uses the original installed LG app and inspects its certificate. CCC trust is unverified; this is not the missing LG CommonAPI service. Approve Entire screen before head-unit launch.",14));
        Button startMirror=button(layout,"Start MirrorLink",true);startMirror.setOnClickListener(v->{openAutoAfterCapture=false;
            if(CarSessionService.active&&preparedUsbLink()&&PhoneFrames.active()){Toast.makeText(this,"MirrorLink is ready; connect to the car",Toast.LENGTH_LONG).show();return;}
            if(!PhoneUsb.ready()){PhoneUsb.setup(this);return;}
            if(!PhoneUsb.preflight(this))return;
            startUsbAfterCapture=true;
            if(PhoneFrames.active())startPhoneUsb();else sharingOptions();
        });
        layout.addView(label("Start Shizuku once, then tap Start MirrorLink and approve Entire screen. No laptop command is needed while Shizuku is running.",14));
        button(layout,"Share Google Maps navigation",false).setOnClickListener(v->{
            if(PhoneFrames.active()||CarSessionService.active){Toast.makeText(this,"Stop the current session before selecting Maps",Toast.LENGTH_LONG).show();return;}
            Intent maps=getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
            if(maps==null){Toast.makeText(this,"Google Maps is not installed",Toast.LENGTH_LONG).show();return;}
            if(!PhoneUsb.ready()){PhoneUsb.setup(this);return;}if(!PhoneUsb.preflight(this))return;
            new AlertDialog.Builder(this).setTitle("Share Maps")
                .setItems(new String[]{"Maps single app · audio optional · view only","Full phone display with Maps · audio and touch optional"},(d,which)->{
                    mapsCaptureRequested=which==0;openMapsAfterCapture=true;startUsbAfterCapture=true;openAutoAfterCapture=false;
                    new AlertDialog.Builder(this).setTitle(which==0?"Select Maps in Android sharing":"Full phone display")
                        .setMessage(which==0?"Choose A single app, then Maps. Android does not expose your selected package to this app. Touch is unavailable for cropped app capture; use full display for touch.":"Choose Entire screen. Other apps and notifications may be visible. This uses the generic phone-display entry, not a Maps-only navigation claim. Enable Accessibility and select car taps if wanted.")
                        .setPositiveButton("Continue",(a,b)->sharingOptions()).setNegativeButton("Cancel",(a,b)->{mapsCaptureRequested=false;openMapsAfterCapture=false;startUsbAfterCapture=false;}).show();
                }).setNegativeButton("Cancel",null).show();
        });
        Button share=button(layout,"Share phone screen only",false);share.setOnClickListener(v->{startUsbAfterCapture=false;openAutoAfterCapture=false;sharingOptions();});
        button(layout,"Mirror Android Auto screen",false).setOnClickListener(v->{
            if(!PhoneUsb.ready()){PhoneUsb.setup(this);return;}if(!PhoneUsb.preflight(this))return;
            startUsbAfterCapture=true;openAutoAfterCapture=true;
            if(PhoneFrames.active()){openAutoAfterCapture=false;startPhoneUsb();openAutoReceiver();}else sharingOptions();
        });
        button(layout,"Open LG MirrorDrive",false).setOnClickListener(v->{
            Intent launch=getPackageManager().getLaunchIntentForPackage("com.lge.mirrordrive");
            if(launch==null){new AlertDialog.Builder(this).setTitle("LG MirrorDrive not installed")
                .setMessage("This legacy app must be installed separately. It targets Android 4.2 and may be blocked on Android 17 or require LG's MirrorLink service. Opening it does not certify our server or enable driving use.")
                .setPositiveButton("OK",null).show();return;}
            try{startActivity(launch);}catch(RuntimeException error){Toast.makeText(this,"LG MirrorDrive could not open on this phone",Toast.LENGTH_LONG).show();}
        });
        button(layout,"Larger text / landscape setup",false).setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Make the car screen easier to read")
            .setMessage("Rotate your phone to landscape with Auto-rotate on. Portrait sharing shrinks the whole screen into the car display. For larger controls, use Android Auto or increase Android Display size and text. These settings affect the phone too; this app will not change them automatically.")
            .setPositiveButton("Display settings",(d,w)->startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS))).setNegativeButton("Close",null).show());
        button(layout,"Android Auto headunit server",false).setOnClickListener(v->startActivity(new Intent().setComponent(new ComponentName("com.google.android.projection.gearhead","com.google.android.projection.gearhead.companion.settings.DefaultSettingsActivity"))));
        Button stop=button(layout,"Stop session",false);stop.setOnClickListener(v->{PhoneUsb.stop(this);AndroidAutoBridge.stop(this);stopService(new Intent(this,PhoneCaptureService.class));PhoneFrames.revoke();stopService(new Intent(this,DiscoveryService.class));stopService(new Intent(this,CarSessionService.class));});
        layout.addView(label("Setup",20));
        button(layout,"Phone-only USB setup (Shizuku)",false).setOnClickListener(v->PhoneUsb.setup(this));
        button(layout,"Prepare USB on this phone",false).setOnClickListener(v->{if(CarSessionService.active&&preparedUsbLink()){Toast.makeText(this,"USB session is already prepared",Toast.LENGTH_SHORT).show();return;}if(!PhoneUsb.ready()){PhoneUsb.setup(this);return;}if(!PhoneUsb.preflight(this))return;s6Requested=true;referenceRequested=true;carRequested=true;requestStart();handler.postDelayed(()->{if(CarSessionService.active)PhoneUsb.prepare(this);},750);});
        button(layout,"Enable optional car touch",false).setOnClickListener(v->startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        layout.addView(label("Enable MirrorLink USB touch in Accessibility if you want car taps, then select touch when sharing. Phone-only USB needs Shizuku running in Wireless debugging mode and your permission. After reboot, start Shizuku again. Keep Wi-Fi/debugging active during USB use; turn them off in settings after Stop.",14));
        LinearLayout advanced=new LinearLayout(this);advanced.setOrientation(LinearLayout.VERTICAL);advanced.setVisibility(android.view.View.GONE);
        button(layout,"Diagnostics and USB controls",false).setOnClickListener(v->advanced.setVisibility(advanced.getVisibility()==android.view.View.VISIBLE?android.view.View.GONE:android.view.View.VISIBLE));layout.addView(advanced);
        interfaces=new Spinner(this);advanced.addView(interfaces);
        button(advanced,"Refresh interfaces",false).setOnClickListener(v->refreshInterfaces());
        button(advanced,"Start discovery",false).setOnClickListener(v->requestStart());
        button(advanced,"Start prepared USB session",false).setOnClickListener(v->startPrepared());
        button(advanced,"Copy diagnostics",false).setOnClickListener(v->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("MirrorLink diagnostics",readLog()));Toast.makeText(this,"Diagnostics copied",Toast.LENGTH_SHORT).show();});
        log=label("",12);log.setTypeface(android.graphics.Typeface.MONOSPACE);advanced.addView(log);
        ScrollView page=new ScrollView(this);page.setFillViewport(true);page.addView(layout);setContentView(page);refreshInterfaces();
        Intent launch = getIntent();
        if (launch.getBooleanExtra("arm_car", false)) {
            String token = launch.getStringExtra("arm_token");
            boolean requestedLegacyVersion = launch.getBooleanExtra("legacy_version", false); launch.removeExtra("legacy_version");
            boolean requestedUnsigned = launch.getBooleanExtra("unsigned_listing", false); launch.removeExtra("unsigned_listing");
            boolean requestedS6 = launch.getBooleanExtra("s6_audio_home", false); launch.removeExtra("s6_audio_home");
            boolean requestedReference = launch.getBooleanExtra("reference_server", false); launch.removeExtra("reference_server");
            boolean requestedUnqualified = launch.getBooleanExtra("unqualified_listing", false); launch.removeExtra("unqualified_listing");
            boolean requestedProfile = launch.getBooleanExtra("profile_listing", false); launch.removeExtra("profile_listing");
            boolean requestedHome = launch.getBooleanExtra("home_listing", false); launch.removeExtra("home_listing");
            boolean boundedTest=launch.getBooleanExtra("bounded_test",true);launch.removeExtra("bounded_test");
            long created = launch.getLongExtra("arm_created_at", 0);
            launch.removeExtra("arm_car"); launch.removeExtra("arm_token"); launch.removeExtra("arm_created_at");
            android.content.SharedPreferences prefs = getSharedPreferences("lab-probe", 0);
            if (ArmRequestPolicy.accept(state != null, System.currentTimeMillis(), created, token,
                    prefs.getString("consumed_arm_token", ""))
                    && prefs.edit().putString("consumed_arm_token", token).commit()) {
                if(!PhoneFrames.active()&&!CarSessionService.active){SessionLimits.select(!boundedTest);updatingDuration=true;duration.setChecked(SessionLimits.seconds()==0);updatingDuration=false;}
                s6Requested = requestedS6; referenceRequested = requestedReference; unqualifiedRequested = requestedUnqualified; profileRequested = requestedProfile; legacyVersionRequested = requestedLegacyVersion; unsignedRequested = requestedUnsigned; homeRequested = requestedHome; carRequested = true; handler.post(this::requestStart);
            } else DiscoveryService.record(this, "CAR_ARM_REQUEST_IGNORED stale/restored/consumed/missing request");
        }
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private Button button(LinearLayout parent,String title,boolean primary){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(17);b.setMinHeight(dp(54));b.setTextColor(Color.WHITE);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(primary?Color.rgb(23,101,211):Color.rgb(32,44,60));bg.setCornerRadius(dp(14));b.setBackground(bg);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(10);parent.addView(b,params);return b;
    }
    private void openAutoReceiver(){handler.postDelayed(()->{try{AndroidAutoBridge.open(this);}catch(RuntimeException error){Toast.makeText(this,"Start Headunit server first and ensure Open Headunit is installed",Toast.LENGTH_LONG).show();}},750);}
    private void startPhoneUsb(){
        startUsbAfterCapture=false;
        if(CarSessionService.active&&preparedUsbLink())return;
        if(!PhoneUsb.ready()||!PhoneUsb.preflight(this)){Toast.makeText(this,"USB setup is not ready; tap Start MirrorLink again after setup",Toast.LENGTH_LONG).show();return;}
        if(!CarSessionService.active){s6Requested=true;referenceRequested=true;carRequested=true;requestStart();}
        waitForPhoneSession(0);
    }
    private void waitForPhoneSession(int attempt){
        if(isFinishing()||isDestroyed())return;
        if(CarSessionService.active){PhoneUsb.prepare(this);return;}
        if(attempt<40)handler.postDelayed(()->waitForPhoneSession(attempt+1),250);
        else Toast.makeText(this,"Session did not start; grant required permissions and retry",Toast.LENGTH_LONG).show();
    }
    private void startPrepared(){
        if(!preparedUsbLink()){Toast.makeText(this,"USB helper preparation required; screen sharing can still start",Toast.LENGTH_LONG).show();return;}
        s6Requested=true;referenceRequested=true;carRequested=true;requestStart();
    }
    private void sharingOptions(){
        if(PhoneFrames.active()){Toast.makeText(this,"Screen sharing is already active",Toast.LENGTH_SHORT).show();return;}
        final boolean[] options=mapsCaptureRequested?new boolean[]{false}:new boolean[]{false,false};
        new AlertDialog.Builder(this).setTitle("Share your screen").setMultiChoiceItems((mapsCaptureRequested?new String[]{"Playback audio (eligible media only)"}:new String[]{"Playback audio","Car taps and drags (Accessibility required)"}),options,(d,which,on)->options[which]=on)
            .setPositiveButton("Continue",(d,w)->requestPhoneSharing(options[0],options.length>1&&options[1])).setNegativeButton("Cancel",(d,w)->{mapsCaptureRequested=false;openMapsAfterCapture=false;startUsbAfterCapture=false;}).show();
    }
    private TextView label(String text, int size) {
        TextView t = new TextView(this); t.setText(text); t.setTextSize(size); t.setTextColor(Color.rgb(224, 233, 242)); t.setPadding(0, 5, 0, 8); return t;
    }
    private void refreshInterfaces() {
        names.clear(); List<String> labels = new ArrayList<>();
        try {
            List<NetworkInterface> all = Collections.list(NetworkInterface.getNetworkInterfaces());
            all.sort(Comparator.comparing(n -> n.getName().startsWith("usb") || n.getName().startsWith("ncm") ? "0" + n.getName() : "1" + n.getName()));
            for (NetworkInterface ni : all) {
                if (!(ni.getName().startsWith("usb") || ni.getName().startsWith("ncm") || ni.getName().startsWith("rndis") || ni.getName().startsWith("wlan"))) continue;
                String ip = "no IPv4";
                for (InetAddress a : Collections.list(ni.getInetAddresses())) if (a instanceof Inet4Address) ip = a.getHostAddress();
                names.add(ni.getName()); labels.add(ni.getName() + " · " + (ni.isUp() ? "up" : "down") + " · " + ip);
            }
        } catch (Exception e) { DiscoveryService.record(this, "Interface read: " + e.getMessage()); }
        if (labels.isEmpty()) labels.add("No USB/Wi-Fi interface available");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels); interfaces.setAdapter(adapter);
    }
    private boolean preparedUsbLink() {
        try {
            NetworkInterface usb = NetworkInterface.getByName("usb0");
            if (usb == null || !usb.isUp()) return false;
            for (InetAddress ip : Collections.list(usb.getInetAddresses()))
                if (ip instanceof Inet4Address && "192.168.7.2".equals(ip.getHostAddress())) return true;
        } catch (Exception unavailable) { return false; }
        return false;
    }
    private void requestStart() {
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 37 && checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) permissions.add("android.permission.ACCESS_LOCAL_NETWORK");
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) permissions.add("android.permission.POST_NOTIFICATIONS");
        if (!permissions.isEmpty()) { requestPermissions(permissions.toArray(new String[0]), 1); return; }
        if (carRequested) startCar(); else startProbe();
    }
    private void startCar() {
        carRequested = false;
        if (Build.VERSION.SDK_INT >= 37 && checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Local network permission is required", Toast.LENGTH_LONG).show(); return;
        }
        stopService(new Intent(this, DiscoveryService.class));
        startForegroundService(new Intent(this, CarSessionService.class).putExtra("s6_audio_home", s6Requested).putExtra("reference_server", referenceRequested).putExtra("unqualified_listing", unqualifiedRequested).putExtra("profile_listing", profileRequested).putExtra("home_listing", homeRequested).putExtra("unsigned_listing", unsignedRequested).putExtra("legacy_version", legacyVersionRequested));
        s6Requested = false; referenceRequested = false; unqualifiedRequested = false; profileRequested = false; homeRequested = false; unsignedRequested = false; legacyVersionRequested = false;
    }
    private void requestPhoneSharing(boolean audio,boolean touch) {
        captureAudioRequested=audio;captureTouchRequested=touch;
        if(touch&&!UsbTouchService.enabled()) {
            new AlertDialog.Builder(this).setTitle("Optional car touch access")
                .setMessage("Android requires you to enable MirrorLink USB touch in Accessibility. This allows tap and drag gestures during sharing. It stays enabled until you turn it off; our app only accepts gestures during an opted-in USB capture session.")
                .setPositiveButton("Open settings",(d,w)->startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton("Cancel",null).show();return;
        }
        if(audio&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},942);return;}
        requestProjection();
    }
    private void requestProjection(){
        android.media.projection.MediaProjectionManager manager=getSystemService(android.media.projection.MediaProjectionManager.class);
        Intent intent=Build.VERSION.SDK_INT>=34?manager.createScreenCaptureIntent(mapsCaptureRequested?android.media.projection.MediaProjectionConfig.createConfigForUserChoice():android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay()):manager.createScreenCaptureIntent();
        startActivityForResult(intent,941);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==941) {
            if(result==RESULT_OK&&data!=null){MapsNavigation.select(mapsCaptureRequested);
                if(mapsCaptureRequested)DiscoveryService.record(this,"MAPS_CAPTURE_SELECTED userChoice=true selectedPackageVerified=false certification=false");
                boolean openMaps=openMapsAfterCapture;openMapsAfterCapture=false;mapsCaptureRequested=false;
                startForegroundService(new Intent(this,PhoneCaptureService.class).putExtra("capture_result",result).putExtra("capture_data",data).putExtra("playback_audio",captureAudioRequested).putExtra("car_touch",captureTouchRequested&&UsbTouchService.enabled()));
                if(startUsbAfterCapture)startPhoneUsb();
                else if(preparedUsbLink()&&!CarSessionService.active)startPrepared();
                if(openMaps)handler.postDelayed(()->{try{Intent maps=getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");if(maps!=null)startActivity(maps);}catch(RuntimeException failed){DiscoveryService.record(this,"MAPS_OPEN_FAILED");}},1000);
                if(openAutoAfterCapture){openAutoAfterCapture=false;openAutoReceiver();}
            }
            else {mapsCaptureRequested=false;openMapsAfterCapture=false;MapsNavigation.select(false);startUsbAfterCapture=false;openAutoAfterCapture=false;DiscoveryService.record(this,"PHONE_CAPTURE_CONSENT_NOT_GRANTED");}
        }
    }
    private void startProbe() {
        int selected = interfaces.getSelectedItemPosition();
        if (selected < 0 || selected >= names.size()) { Toast.makeText(this, "No interface selected", Toast.LENGTH_SHORT).show(); return; }
        if (Build.VERSION.SDK_INT >= 37 && checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) { Toast.makeText(this, "Local network permission is required", Toast.LENGTH_LONG).show(); return; }
        startForegroundService(new Intent(this, DiscoveryService.class).putExtra("interface", names.get(selected)));
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if(code==942){captureAudioRequested=grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED;if(!captureAudioRequested)Toast.makeText(this,"Playback permission denied; visual sharing only",Toast.LENGTH_LONG).show();requestProjection();return;}
        if (code == 1) { if (carRequested) startCar(); else startProbe(); }
    }
    private String readLog() {
        try (FileInputStream in = openFileInput("discovery.log")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) != -1;) out.write(buffer, 0, n);
            String content = out.toString("UTF-8"); return content.substring(Math.max(0, content.length() - 16000));
        } catch (IOException e) { return "No discovery traffic recorded."; }
    }
    private void renderLog() {
        if(CarSessionService.active||PhoneFrames.active())getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String currentStatus=(PhoneUsb.status.startsWith("USB preparation failed")?PhoneUsb.status:CarSessionService.active?CarSessionService.status:PhoneUsb.status)+" · "+PhoneCaptureService.status;
        if(!currentStatus.equals(lastRenderedStatus)){lastRenderedStatus=currentStatus;status.setText(currentStatus);}
        if(log.getParent() instanceof android.view.View&&((android.view.View)log.getParent()).getVisibility()==android.view.View.VISIBLE){String current=readLog();if(!current.equals(lastRenderedLog)){lastRenderedLog=current;log.setText(current);}}
    }
    @Override public void onResume() { super.onResume(); handler.post(refreshLog); }
    @Override public void onPause() { handler.removeCallbacks(refreshLog); super.onPause(); }
}
