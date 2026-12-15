package dev.mirrorlink.lab;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.LinkProperties;
import android.os.*;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public final class DiscoveryService extends Service {
    public static final String STOP = "dev.mirrorlink.lab.STOP";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private DiscoveryServer server;
    private WifiManager.MulticastLock multicast;
    public static volatile String status = "Stopped";
    public static synchronized void record(Context context, String message) {
        String clean = message.replace('\n', ' ').replace('\r', ' ');
        String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + " " + clean;
        Log.i("MirrorLinkLab", line);
        File file = new File(context.getFilesDir(), "discovery.log");
        try {
            if (file.length() > 512 * 1024) {
                File previous = new File(context.getFilesDir(), "discovery.previous.log");
                previous.delete(); file.renameTo(previous);
            }
            try (FileWriter out = new FileWriter(file, true)) { out.write(line + "\n"); }
        } catch (IOException e) { Log.e("MirrorLinkLab", "Cannot save diagnostic log", e); }
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("discovery", "Discovery probe", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, DiscoveryService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, "discovery")
            .setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("MirrorLink discovery probe")
            .setContentText("Listening only. Screen sharing is not implemented.").setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "Stop", stop).build()).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(1, notification);
        String name = intent.getStringExtra("interface");
        status = "Starting " + name;
        worker.execute(() -> {
            cleanup();
            try {
                NetworkInterface ni = NetworkInterface.getByName(name);
                if (ni == null || !ni.isUp()) throw new IOException("Selected interface is not up");
                InetAddress address = null;
                for (InetAddress candidate : Collections.list(ni.getInetAddresses())) if (candidate instanceof Inet4Address && !candidate.isLoopbackAddress()) { address = candidate; break; }
                if (address == null) {
                    ConnectivityManager cm = getSystemService(ConnectivityManager.class);
                    for (Network network : cm.getAllNetworks()) {
                        LinkProperties lp = cm.getLinkProperties(network);
                        if (lp != null && name.equals(lp.getInterfaceName())) record(this, "Reported network " + network + " addresses=" + lp.getLinkAddresses() + "; no kernel IPv4 visible");
                    }
                    throw new IOException("No usable IPv4 address on " + name + ". Check diagnostics; reported tethering addresses may not be assigned.");
                }
                WifiManager wifi = (WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
                multicast = wifi.createMulticastLock("mirrorlink-lab"); multicast.setReferenceCounted(false); multicast.acquire();
                String uuid = getSharedPreferences("probe", 0).getString("uuid", null);
                if (uuid == null) { uuid = UUID.randomUUID().toString(); getSharedPreferences("probe", 0).edit().putString("uuid", uuid).apply(); }
                server = new DiscoveryServer(uuid, ni, address, 49152, message -> record(this, message));
                server.start(); status = "Listening on " + name + " / " + address.getHostAddress() + ":49152";
            } catch (Exception e) {
                status = "Stopped: " + e.getMessage(); record(this, status); cleanup(); stopSelfResult(startId);
            }
        });
        return START_NOT_STICKY;
    }
    private void cleanup() {
        if (server != null) { server.close(); server = null; }
        if (multicast != null) { if (multicast.isHeld()) multicast.release(); multicast = null; }
    }
    @Override public void onDestroy() {
        worker.execute(() -> { cleanup(); if (!status.startsWith("Stopped:")) status = "Stopped"; record(this, "Probe stopped"); });
        worker.shutdown(); super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
