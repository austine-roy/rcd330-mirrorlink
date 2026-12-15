package dev.mirrorlink.lab;

import android.content.*;
import android.database.Cursor;
import android.net.*;
import android.os.*;
import java.net.*;
import java.util.*;
import java.io.DataInputStream;

/** Debug-only shell endpoint. Callback ownership stays in the app across ADB restarts. */
public final class ReservationProvider extends ContentProvider {
    private static final Map<String, IBinder> callbacks = new HashMap<>();
    private DiscoveryServer probe;
    private android.net.wifi.WifiManager.MulticastLock multicast;
    private final Handler expiry = new Handler(Looper.getMainLooper());
    private final Runnable stopExpired = () -> { synchronized (ReservationProvider.this) { stopProbe(); } };
    private void stopProbe() {
        expiry.removeCallbacks(stopExpired);
        if (probe != null) { probe.close(); probe = null; }
        if (multicast != null) { if (multicast.isHeld()) multicast.release(); multicast = null; }
    }
    @Override public boolean onCreate() { return true; }
    @Override public synchronized Bundle call(String method, String arg, Bundle extras) {
        if (Binder.getCallingUid() != 2000) throw new SecurityException("ADB shell only");
        if ((getContext().getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) throw new SecurityException("Debug build only");
        Bundle out = new Bundle();
        if (method.equals("car-status") || method.equals("car-stop")) {
            long token = Binder.clearCallingIdentity();
            try {
                if (method.equals("car-stop")) getContext().stopService(new Intent(getContext(), CarSessionService.class));
                out.putBoolean("active", CarSessionService.active);
                out.putString("report", "CAR_ACTIVE=" + CarSessionService.active + " PID=" + android.os.Process.myPid() + " STATUS=" + CarSessionService.status);
            } finally { Binder.restoreCallingIdentity(token); }
            return out;
        }
        if (method.equals("callback")) {
            if (arg == null || !arg.endsWith(".ITetheredInterfaceCallback") || !arg.startsWith("android.net.")) throw new IllegalArgumentException("Invalid callback descriptor");
            IBinder callback = callbacks.get(arg);
            if (callback == null) {
                final String descriptor = arg;
                callback = new Binder() {
                    @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                        if (code == INTERFACE_TRANSACTION) { if (reply != null) reply.writeString(descriptor); return true; }
                        data.enforceInterface(descriptor);
                        DiscoveryService.record(getContext(), "APP_RESERVATION_CALLBACK=" + code + " PID=" + android.os.Process.myPid());
                        return true;
                    }
                };
                callbacks.put(arg, callback);
            }
            out.putBinder("callback", callback); out.putInt("pid", android.os.Process.myPid()); return out;
        }
        if (method.equals("start-probe") || method.equals("start-screen-probe") || method.equals("start-home-probe") || method.equals("start-unsigned-probe") || method.equals("start-legacy-version-probe") || method.equals("start-profile-probe") || method.equals("start-unqualified-probe") || method.equals("start-reference-probe") || method.equals("start-s6-probe") || method.equals("stop-probe")) {
            long token = Binder.clearCallingIdentity();
            try {
                stopProbe();
                if (!method.equals("stop-probe")) {
                    NetworkInterface ni = NetworkInterface.getByName("usb0");
                    InetAddress address = null;
                    if (ni != null) for (InetAddress a : Collections.list(ni.getInetAddresses()))
                        if (a instanceof Inet4Address && a.isSiteLocalAddress()) { address = a; break; }
                    if (address == null) throw new IllegalStateException("No private USB IPv4");
                    android.content.SharedPreferences prefs = getContext().getSharedPreferences("lab-probe", 0);
                    String uuid = prefs.getString("uuid", null);
                    if (uuid == null) { uuid = UUID.randomUUID().toString(); prefs.edit().putString("uuid", uuid).apply(); }
                    android.net.wifi.WifiManager wifi = getContext().getSystemService(android.net.wifi.WifiManager.class);
                    multicast = wifi.createMulticastLock("usb-discovery-probe"); multicast.acquire();
                    probe = new DiscoveryServer(uuid, ni, address, 49152, message -> DiscoveryService.record(getContext(), message), !method.equals("start-probe"), method.equals("start-home-probe"), method.equals("start-unsigned-probe") || method.equals("start-legacy-version-probe"), method.equals("start-legacy-version-probe"), method.equals("start-profile-probe") || method.equals("start-unqualified-probe"), method.equals("start-unqualified-probe"));
                    if (method.equals("start-s6-probe")) probe.enableS6AudioHome(); else if (method.equals("start-reference-probe")) probe.enableReferenceMode();
                    probe.setAndroidAutoBridge(AndroidAutoBridge::available,AndroidAutoBridge::ready);
                probe.setTouchSink(UsbTouchService::available,UsbTouchService::pointer);
                    probe.start();
                    expiry.postDelayed(stopExpired, 90000);
                    out.putString("report", "PROBE_STARTED PID=" + android.os.Process.myPid() + " LOCATION=http://" + address.getHostAddress() + ":49152/tmserverdevice.xml");
                } else out.putString("report", "PROBE_STOPPED");
            } catch (Exception e) { stopProbe(); throw new IllegalStateException("Probe failed", e); }
            finally { Binder.restoreCallingIdentity(token); }
            return out;
        }
        if (!method.equals("diagnose")) throw new IllegalArgumentException("Unknown method");
        long identity = Binder.clearCallingIdentity();
        StringBuilder report = new StringBuilder("APP_UID=" + android.os.Process.myUid() + " PID=" + android.os.Process.myPid() + "\n");
        try {
            NetworkInterface ni = NetworkInterface.getByName("usb0");
            report.append("INTERFACE ").append(ni == null ? "absent" : Collections.list(ni.getInetAddresses())).append('\n');
            ConnectivityManager cm = getContext().getSystemService(ConnectivityManager.class);
            for (Network n : cm.getAllNetworks()) {
                LinkProperties lp = cm.getLinkProperties(n);
                if (lp == null || !"usb0".equals(lp.getInterfaceName())) continue;
                report.append("NETWORK ").append(n).append(" addresses=").append(lp.getLinkAddresses()).append('\n');
                for (LinkAddress la : lp.getLinkAddresses()) {
                    try (ServerSocket server = new ServerSocket()) {
                        server.bind(new InetSocketAddress(la.getAddress(), 0)); report.append("BIND_OK ").append(la).append('\n');
                    } catch (Exception e) { report.append("BIND_FAIL ").append(la).append(' ').append(e).append('\n'); }
                }
                if (arg != null) {
                    try (Socket socket = n.getSocketFactory().createSocket()) { echo(socket, arg, report, "NETWORK_TCP"); }
                    catch (Exception e) { report.append("NETWORK_TCP_FAIL ").append(e).append('\n'); }
                }
            }
            if (arg != null && ni != null) for (InetAddress local : Collections.list(ni.getInetAddresses())) {
                if (!(local instanceof Inet4Address)) continue;
                try (Socket socket = new Socket()) {
                    socket.bind(new InetSocketAddress(local, 0)); echo(socket, arg, report, "DIRECT_TCP");
                } catch (Exception e) { report.append("DIRECT_TCP_FAIL ").append(e).append('\n'); }
            }
        } catch (Exception e) { report.append("ERROR ").append(e).append('\n'); }
        finally { Binder.restoreCallingIdentity(identity); }
        out.putString("report", report.toString()); return out;
    }
    private static void echo(Socket socket, String peer, StringBuilder report, String label) throws Exception {
        InetAddress remote = InetAddress.getByName(peer);
        if (!remote.isSiteLocalAddress() && !remote.isLinkLocalAddress()) throw new IllegalArgumentException("Local peer required");
        socket.connect(new InetSocketAddress(remote, 49153), 2500); socket.setSoTimeout(2500);
        byte[] bytes = "mirrorlink-test\n".getBytes("UTF-8"), received = new byte[bytes.length];
        socket.getOutputStream().write(bytes); new DataInputStream(socket.getInputStream()).readFully(received);
        if (!Arrays.equals(bytes, received)) throw new java.io.IOException("Echo mismatch");
        report.append(label).append("_PASS exactEcho=").append(bytes.length).append('\n');
    }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o) { throw new UnsupportedOperationException(); }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u,ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u,String s,String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u,ContentValues v,String s,String[] a) { throw new UnsupportedOperationException(); }
}
