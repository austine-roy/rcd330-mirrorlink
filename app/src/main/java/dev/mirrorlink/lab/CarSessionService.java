package dev.mirrorlink.lab;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** User-visible, bounded discovery session. USB control remains in the shell helper. */
public final class CarSessionService extends Service {
    public static volatile boolean active;
    public static volatile long deadline;
    public static volatile String status = "Car test stopped";
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private DiscoveryServer server;
    private WifiManager.MulticastLock multicast;
    private String binding = "";
    private boolean homeListing;
    private boolean profileListing;
    private boolean unqualifiedListing;
    private boolean referenceServer;
    private boolean s6AudioHome;
    private boolean unsignedListing;
    private boolean legacyVersion;
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || DiscoveryService.STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if (active) return START_NOT_STICKY;
        s6AudioHome = intent.getBooleanExtra("s6_audio_home", false);
        referenceServer = intent.getBooleanExtra("reference_server", false);
        legacyVersion = intent.getBooleanExtra("legacy_version", false);
        unsignedListing = intent.getBooleanExtra("unsigned_listing", false);
        unqualifiedListing = intent.getBooleanExtra("unqualified_listing", false);
        profileListing = intent.getBooleanExtra("profile_listing", false);
        homeListing = intent.getBooleanExtra("home_listing", false);
        if (s6AudioHome && !referenceServer) { DiscoveryService.record(this,"S6_ARM_REJECTED requiresReference=true"); stopSelf(); return START_NOT_STICKY; }
        if (referenceServer && (homeListing || profileListing || unsignedListing || legacyVersion || unqualifiedListing)) {
            DiscoveryService.record(this, "REFERENCE_ARM_REJECTED mixedVariants=true"); stopSelf(); return START_NOT_STICKY;
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("car-test", "Parked head-unit test", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 20, new Intent(this, CarSessionService.class).setAction(DiscoveryService.STOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 21, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "car-test").setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("MirrorLink · "+SessionLimits.label()+"")
            .setContentText("Parked testing only. Tap Stop to end the session.")
            .setContentIntent(open).addAction(new Notification.Action.Builder(null, "Stop", stop).build()).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(2, n);
        active = true; deadline = SessionLimits.deadline(SystemClock.elapsedRealtime(),1000L);
        status = "Car test armed: waiting for USB network";
        DiscoveryService.record(this, "CAR_SESSION_ARMED expiresInSeconds="+SessionLimits.seconds()+" homeListing=" + homeListing + " s6AudioHome=" + s6AudioHome + " referenceServer=" + referenceServer + " profileListing=" + profileListing + " unqualifiedListing=" + unqualifiedListing + " unsignedListing=" + unsignedListing + " implicitLegacyVersion=" + legacyVersion);
        worker.scheduleWithFixedDelay(this::tick, 0, 1, TimeUnit.SECONDS);
        return START_NOT_STICKY;
    }
    private void tick() {
        if (!active || SystemClock.elapsedRealtime() >= deadline) {
            active = false; status = "Car test expired"; stopSelf(); return;
        }
        try {
            NetworkInterface ni = NetworkInterface.getByName("usb0");
            InetAddress address = null;
            if (ni != null && ni.isUp()) for (InetAddress a : Collections.list(ni.getInetAddresses()))
                if (a instanceof Inet4Address && a.isSiteLocalAddress()) { address = a; break; }
            if (address == null) {
                cleanup(); status = "Car test: waiting for USB network · " + remaining() + "s"; return;
            }
            int prefix = -1;
            for (InterfaceAddress item : ni.getInterfaceAddresses())
                if (address.equals(item.getAddress())) prefix = item.getNetworkPrefixLength();
            if (!CarNetworkPolicy.accepts(address.getHostAddress(), prefix)) {
                cleanup(); active = false;
                DiscoveryService.record(this, "CAR_NETWORK_REJECTED expected=192.168.7.2/24 actual=" + address.getHostAddress() + "/" + prefix);
                status = "Car test stopped: unexpected USB network";
                stopSelf(); return;
            }
            String current = ni.getIndex() + "/" + address.getHostAddress();
            if (server == null || !current.equals(binding)) {
                cleanup();
                WifiManager wifi = getSystemService(WifiManager.class);
                multicast = wifi.createMulticastLock("mirrorlink-car-test"); multicast.setReferenceCounted(false); multicast.acquire();
                android.content.SharedPreferences prefs = getSharedPreferences("lab-probe", 0);
                String uuid = prefs.getString("uuid", null);
                if (uuid == null) { uuid = UUID.randomUUID().toString(); prefs.edit().putString("uuid", uuid).apply(); }
                server = new DiscoveryServer(uuid, ni, address, 49152, message -> DiscoveryService.record(this, message), true, homeListing, unsignedListing, legacyVersion, profileListing, unqualifiedListing);
                if (s6AudioHome) server.enableS6AudioHome(); else if (referenceServer) server.enableReferenceMode();
                boolean galaxyS6Identity = getSharedPreferences("controls",0).getBoolean("galaxy_s6_identity",false);
                server.setGalaxyS6Identity(galaxyS6Identity);
                DiscoveryService.record(this,"DEVICE_IDENTITY mode="+(galaxyS6Identity?"galaxy-s6-metadata":"lab")+" certification=false");
                boolean lgRegistered=getSharedPreferences("controls",0).getBoolean("lg_bridge",false)&&InstalledLgApp.register(this);
                server.setLgBridge(()->lgRegistered&&PhoneFrames.active()&&!MapsNavigation.available()&&!AndroidAutoBridge.available(),id->PhoneUsb.launchShortcut(this,id));
                boolean twoApps=getSharedPreferences("controls",0).getBoolean("headunit_two_apps",false);
                server.setHeadunitLauncher(()->twoApps&&PhoneFrames.active()&&!MapsNavigation.available()&&!AndroidAutoBridge.available(),id->PhoneUsb.launchShortcut(this,id));
                server.setAndroidAutoBridge(AndroidAutoBridge::available,AndroidAutoBridge::ready);
                server.setTouchSink(UsbTouchService::available,UsbTouchService::pointer);
                server.start(); binding = current;
                DiscoveryService.record(this, "CAR_USB_LISTENING " + current);
            }
            status = "Car test listening: " + address.getHostAddress() + " · " + (deadline==Long.MAX_VALUE?"Until stopped":remaining()+"s remaining");
        } catch (Exception e) {
            cleanup(); status = "Car test waiting: " + e.getMessage(); DiscoveryService.record(this, status);
        }
    }
    private long remaining() { return Math.max(0, (deadline - SystemClock.elapsedRealtime()) / 1000); }
    private void cleanup() {
        if (server != null) { server.close(); server = null; }
        binding = "";
        if (multicast != null) { if (multicast.isHeld()) multicast.release(); multicast = null; }
    }
    @Override public void onDestroy() {
        AndroidAutoBridge.stop(this);
        
        stopService(new Intent(this,PhoneCaptureService.class));PhoneFrames.revoke();
        active = false; deadline = 0; status = "Car test stopped; USB helper cleanup requested";
        worker.execute(this::cleanup); worker.shutdown();
        DiscoveryService.record(this, "CAR_SESSION_STOPPED"); super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
