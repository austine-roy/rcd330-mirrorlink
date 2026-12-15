package dev.mirrorlink.lab;

import android.app.Instrumentation;
import android.net.*;
import android.os.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.DataInputStream;

/** Development diagnostics executed under the application's own UID. */
public final class NetworkDiagnostics extends Instrumentation {
    private Bundle arguments;
    private final StringBuilder report = new StringBuilder();
    private final Map<Network, LinkProperties> links = new ConcurrentHashMap<>();
    private synchronized void record(String line) {
        report.append(line).append('\n'); DiscoveryService.record(getTargetContext(), line);
    }
    @Override public void onCreate(Bundle args) { arguments = args == null ? new Bundle() : args; start(); }
    private void echo(Socket socket, InetAddress remote, String label) throws Exception {
        socket.connect(new InetSocketAddress(remote, 49153), 3000); socket.setSoTimeout(3000);
        byte[] payload = "mirrorlink-test\n".getBytes("UTF-8"), received = new byte[payload.length];
        socket.getOutputStream().write(payload);
        new DataInputStream(socket.getInputStream()).readFully(received);
        if (!Arrays.equals(payload, received)) throw new java.io.IOException("Echo mismatch");
        record(label + "_PASS exactEcho=" + payload.length + " local=" + socket.getLocalAddress());
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        if("lg-registration".equals(arguments.getString("mode"))){
            boolean valid=InstalledLgApp.register(getTargetContext());
            result.putString("stream",valid?"LG_REGISTRATION_PASS originalPackage=true publicCertificatePresent=true cccTrustVerified=false":"LG_REGISTRATION_FAIL");
            finish(valid?-1:0,result);return;
        }
        ConnectivityManager cm = getTargetContext().getSystemService(ConnectivityManager.class);
        ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override public void onLinkPropertiesChanged(Network network, LinkProperties lp) {
                links.put(network, lp);
                record("LOCAL_NETWORK " + network + " iface=" + lp.getInterfaceName() + " addresses=" + lp.getLinkAddresses());
            }
        };
        boolean registered = false;
        try {
            record("APP_UID=" + android.os.Process.myUid() + " SDK=" + Build.VERSION.SDK_INT);
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (ni.getName().matches("(usb|ncm|rndis)[0-9]+")) record("JAVA_INTERFACE " + ni.getName() + " " + Collections.list(ni.getInetAddresses()));
            }
            for (Network network : cm.getAllNetworks()) {
                LinkProperties lp = cm.getLinkProperties(network);
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (lp != null) { links.put(network, lp); record("NETWORK " + network + " iface=" + lp.getInterfaceName() + " addresses=" + lp.getLinkAddresses() + " local=" + (Build.VERSION.SDK_INT >= 35 && caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_LOCAL_NETWORK))); }
            }
            if (Build.VERSION.SDK_INT >= 35) {
                cm.registerNetworkCallback(new NetworkRequest.Builder().clearCapabilities().addCapability(NetworkCapabilities.NET_CAPABILITY_LOCAL_NETWORK).build(), callback);
                registered = true; Thread.sleep(2500);
            }
            String iface = arguments.getString("interface", "usb0"), peer = arguments.getString("peer");
            for (Map.Entry<Network,LinkProperties> entry : links.entrySet()) {
                if (!iface.equals(entry.getValue().getInterfaceName())) continue;
                for (LinkAddress la : entry.getValue().getLinkAddresses()) {
                    try (ServerSocket server = new ServerSocket()) {
                        server.bind(new InetSocketAddress(la.getAddress(), 0)); record("BIND_OK " + la);
                    } catch (Exception e) { record("BIND_FAIL " + la + " " + e); }
                }
                if (peer != null) {
                    InetAddress remote = InetAddress.getByName(peer);
                    if (!remote.isSiteLocalAddress() && !remote.isLinkLocalAddress()) throw new IllegalArgumentException("Local peer required");
                    try (Socket socket = entry.getKey().getSocketFactory().createSocket()) {
                        echo(socket, remote, "NETWORK_TCP");
                    } catch (Exception e) { record("TCP_FAIL " + e); }
                }
            }
            if (peer != null) {
                InetAddress remote = InetAddress.getByName(peer);
                if (!remote.isSiteLocalAddress() && !remote.isLinkLocalAddress()) throw new IllegalArgumentException("Local peer required");
                NetworkInterface ni = NetworkInterface.getByName(iface);
                if (ni != null) for (InetAddress local : Collections.list(ni.getInetAddresses())) {
                    if (!(local instanceof Inet4Address)) continue;
                    try (Socket socket = new Socket()) {
                        socket.bind(new InetSocketAddress(local, 0)); echo(socket, remote, "DIRECT_TCP");
                    } catch (Exception e) { record("DIRECT_TCP_FAIL " + e); }
                }
            }
            result.putString("report", report.toString()); finish(0, result);
        } catch (Exception e) { record("DIAGNOSTIC_FAIL " + e); result.putString("report", report.toString()); finish(1, result); }
        finally { if (registered) cm.unregisterNetworkCallback(callback); }
    }
}
