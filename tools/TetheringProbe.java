import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import java.lang.reflect.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.io.File;

/** Temporary local-only NCM request, using the ADB shell's TETHER_PRIVILEGED permission. */
public final class TetheringProbe {
    private static final class Result extends Binder {
        final CountDownLatch done = new CountDownLatch(1);
        volatile int result = -1;
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == IBinder.INTERFACE_TRANSACTION) { if (reply != null) reply.writeString("android.net.IIntResultListener"); return true; }
            if (code == 1) { data.enforceInterface("android.net.IIntResultListener"); result = data.readInt(); done.countDown(); return true; }
            return false;
        }
    }
    static String command(String... args) throws Exception {
        java.lang.Process process = new ProcessBuilder(args).redirectErrorStream(true).start();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        java.util.concurrent.atomic.AtomicReference<Exception> failure = new java.util.concurrent.atomic.AtomicReference<>();
        Thread drain = new Thread(() -> {
            try (java.io.InputStream in = process.getInputStream()) {
                byte[] bytes = new byte[4096]; int n;
                while ((n = in.read(bytes)) != -1) {
                    int keep = Math.min(n, 1048576 - out.size());
                    if (keep > 0) out.write(bytes, 0, keep);
                }
            } catch (Exception e) { failure.set(e); }
        }, "diagnostic-output");
        drain.setDaemon(true); drain.start();
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly(); drain.join(1000); throw new IllegalStateException("Diagnostic command timed out");
        }
        drain.join(1000);
        if (drain.isAlive()) { process.getInputStream().close(); throw new IllegalStateException("Diagnostic output stalled"); }
        if (failure.get() != null) throw failure.get();
        if (process.exitValue() != 0) throw new IllegalStateException("Diagnostic command failed");
        if (out.size() == 1048576) throw new IllegalStateException("Diagnostic output truncated");
        return out.toString("UTF-8");
    }
    private static void event(String message) {
        System.out.println("AT=" + java.time.OffsetDateTime.now() + " ELAPSED_MS=" + android.os.SystemClock.elapsedRealtime() + " " + message);
        System.out.flush();
    }
    private static final class Monitor {
        final java.time.LocalDateTime since = java.time.LocalDateTime.now();
        final java.util.Set<String> seen = new java.util.HashSet<>();
        String previous = "";
        String unsafeReason = "diagnostic-unavailable";
        long lastEmission;
        void sample() {
            unsafeReason = "diagnostic-unavailable";
            try {
                String usb = command("dumpsys", "-t", "3", "usb");
                String tether = command("dumpsys", "-t", "3", "tethering");
                String reason = TransportDiagnostics.unsafeReason(TransportDiagnostics.tether(tether));
                String addresses;
                try { addresses = command("ip", "-brief", "addr", "show", "usb0").trim(); }
                catch (Exception absent) { addresses = "usb0 absent"; }
                String wifi;
                try { wifi = command("ip", "-4", "addr", "show", "wlan0").contains("inet ") ? "ipv4-present" : "no-ipv4"; }
                catch (Exception absent) { wifi = "absent"; }
                String state = "pid=" + android.os.Process.myPid() + " uid=" + android.os.Process.myUid()
                    + " config=" + command("getprop", "sys.usb.config").trim()
                    + " state=" + command("getprop", "sys.usb.state").trim()
                    + " usb={" + TransportDiagnostics.usb(usb) + "} addresses=" + addresses.replace('\n', '|')
                    + " wifi=" + wifi + " wirelessDebug=" + command("settings", "get", "global", "adb_wifi_enabled").trim()
                    + " adbd=" + command("getprop", "init.svc.adbd").trim()
                    + " tether={" + TransportDiagnostics.tether(tether) + "}";
                long now = android.os.SystemClock.elapsedRealtime();
                if (!state.equals(previous) || now - lastEmission >= 15000) {
                    event("TRANSPORT " + state); previous = state; lastEmission = now;
                }
                unsafeReason = reason;
                for (String line : TransportDiagnostics.tetherEvents(tether, since))
                    if (seen.size() < 1024 && seen.add(line)) event("TETHER_EVENT " + line);
                for (String line : TransportDiagnostics.dhcp(command("dumpsys", "-t", "3", "network_stack"), since))
                    if (seen.size() < 1024 && seen.add(line)) event("DHCP_EVENT " + line);
            } catch (Exception e) { event("DIAGNOSTIC_UNAVAILABLE " + e.getClass().getSimpleName() + " " + e.getMessage()); }
        }
    }
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("snapshot")) { new Monitor().sample(); return; }
        Monitor monitor = new Monitor();
        String endReason = "start-failed";
        event("HELPER_START pid=" + android.os.Process.myPid() + " uid=" + android.os.Process.myUid());
        Class<?> api = Class.forName("android.net.ITetheringConnector");
        Class<?> manager = Class.forName("android.net.TetheringManager");
        Class<?> parcelClass = Class.forName("android.net.TetheringRequestParcel");
        if (args.length == 0 || args[0].equals("inspect")) {
            for (Method m : api.getMethods()) if (m.getName().contains("Tethering")) System.out.println(m);
            for (Field f : parcelClass.getFields()) System.out.println(f);
            System.out.println("LOCAL_SCOPE=" + manager.getField("CONNECTIVITY_SCOPE_LOCAL").get(null)); return;
        }
        if (!args[0].equals("probe") && !args[0].equals("watch") && !args[0].equals("car") && !args[0].equals("stop")) throw new IllegalArgumentException("inspect | probe | watch | stop");
        Object handle = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "tethering");
        Object connector = Class.forName("android.net.ITetheringConnector$Stub").getMethod("asInterface", IBinder.class).invoke(null, handle);
        Class<?> listener = Class.forName("android.net.IIntResultListener");
        int ncm = manager.getField("TETHERING_NCM").getInt(null);
        if (args[0].equals("stop")) {
            Result stopped = new Result();
            Object stopListener = Class.forName("android.net.IIntResultListener$Stub").getMethod("asInterface", IBinder.class).invoke(null, stopped);
            api.getMethod("stopTethering", int.class, String.class, String.class, listener).invoke(connector, ncm, "com.android.shell", null, stopListener);
            stopped.done.await(10, TimeUnit.SECONDS);
            System.out.println("STOP_RESULT=" + stopped.result); return;
        }
        Class<?> builderClass = Class.forName("android.net.TetheringManager$TetheringRequest$Builder");
        Object builder = builderClass.getConstructor(int.class).newInstance(ncm);
        builderClass.getMethod("setConnectivityScope", int.class).invoke(builder, manager.getField("CONNECTIVITY_SCOPE_LOCAL").getInt(null));
        if (java.util.Arrays.asList(args).contains("mirrorlink-ip")) {
            for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                if (ni.getName().equals("usb0")) continue;
                for (java.net.InetAddress address : java.util.Collections.list(ni.getInetAddresses()))
                    if (address instanceof java.net.Inet4Address && address.getHostAddress().startsWith("192.168.7."))
                        throw new IllegalStateException("192.168.7.0/24 already used by " + ni.getName());
            }
            builderClass.getMethod("setStaticIpv4Addresses", android.net.LinkAddress.class, android.net.LinkAddress.class)
                .invoke(builder, android.net.LinkAddress.class.getConstructor(String.class).newInstance("192.168.7.2/24"), android.net.LinkAddress.class.getConstructor(String.class).newInstance("192.168.7.44/24"));
            event("MIRRORLINK_DHCP_REQUEST server=192.168.7.2/24 client=192.168.7.44/24 scope=local");
        }
        Object builtRequest = builderClass.getMethod("build").invoke(builder);
        Object request = builtRequest.getClass().getMethod("getParcel").invoke(builtRequest);
        Method start = api.getMethod("startTethering", parcelClass, String.class, String.class, listener);
        Method stop = api.getMethod("stopTethering", int.class, String.class, String.class, listener);
        Result started = new Result();
        Object startListener = Class.forName("android.net.IIntResultListener$Stub").getMethod("asInterface", IBinder.class).invoke(null, started);
        boolean car = args[0].equals("car");
        boolean preAttach = java.util.Arrays.asList(args).contains("pre-attach");
        boolean temporaryDefault = java.util.Arrays.asList(args).contains("default-ncm");
        boolean defaultChanged = false;
        if (temporaryDefault && !command("dumpsys", "-t", "3", "usb").contains("screen_unlocked_functions=MTP"))
            throw new IllegalStateException("Temporary default experiment requires original MTP default");
        if (car && !AppReservation.call("car-status", null).getBoolean("active")) throw new IllegalStateException("Arm the visible car session first");
        try {
            monitor.sample();
            if (!monitor.unsafeReason.isEmpty()) {
                endReason = monitor.unsafeReason;
                throw new IllegalStateException("Unsafe initial tether state: " + endReason);
            }
            start.invoke(connector, request, "com.android.shell", null, startListener);
            if (!started.done.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Tethering callback timed out");
            System.out.println("START_RESULT=" + started.result); System.out.flush();
            if (started.result == 0) {
                endReason = "running";
                monitor.sample();
                if (!monitor.unsafeReason.isEmpty()) {
                    endReason = monitor.unsafeReason;
                    throw new IllegalStateException("Unsafe started tether state: " + endReason);
                }
                if (temporaryDefault) {
                    defaultChanged = true;
                    command("svc", "usb", "setScreenUnlockedFunctions", "ncm");
                    event("USB_DEFAULT_TEMPORARY original=mtp requested=ncm");
                }
                File stopFile = new File("/data/local/tmp/mirrorlink-ncm.stop");
                long deadline = car ? Long.MAX_VALUE : System.nanoTime() + TimeUnit.SECONDS.toNanos(180);
                boolean watch = args[0].equals("watch") || car;
                int retries = 0;
                long nextCheck = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                System.out.println("OWNER_PID=" + android.os.Process.myPid() + " WATCH=" + watch); System.out.flush();
                while (System.nanoTime() < deadline && !stopFile.exists()) {
                    Thread.sleep(500);
                    if (car && !AppReservation.call("car-status", null).getBoolean("active")) { endReason = "app-stop-or-expiry"; break; }
                    if (System.nanoTime() < nextCheck) continue;
                    nextCheck = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                    monitor.sample();
                    if (!monitor.unsafeReason.isEmpty()) {
                        endReason = monitor.unsafeReason;
                        throw new IllegalStateException("Local-only guard: " + endReason);
                    }
                    if (!watch) continue;
                    String functions = command("getprop", "sys.usb.state").trim();
                    if (functions.startsWith("ncm")) continue;
                    String usb = command("dumpsys", "-t", "3", "usb");
                    boolean connected = java.util.regex.Pattern.compile("(?m)^\\s*connected=true\\s*$").matcher(usb).find();
                    if (!connected && !preAttach) continue;
                    event("RECOVERY_POLICY preAttach=" + preAttach + " connected=" + connected);
                    if (++retries > 3) { endReason = "retry-limit"; throw new IllegalStateException("Recovery retry limit reached"); }
                    event("RECOVERY_ATTEMPT=" + retries + " OLD_FUNCTIONS=" + functions);
                    Result ended = new Result();
                    Object endedListener = Class.forName("android.net.IIntResultListener$Stub").getMethod("asInterface", IBinder.class).invoke(null, ended);
                    stop.invoke(connector, ncm, "com.android.shell", null, endedListener);
                    ended.done.await(5, TimeUnit.SECONDS);
                    Result resumed = new Result();
                    Object resumedListener = Class.forName("android.net.IIntResultListener$Stub").getMethod("asInterface", IBinder.class).invoke(null, resumed);
                    start.invoke(connector, request, "com.android.shell", null, resumedListener);
                    resumed.done.await(5, TimeUnit.SECONDS);
                    event("RECOVERY_RESULT=" + resumed.result);
                    if (resumed.result != 0) throw new IllegalStateException("Recovery start denied: " + resumed.result);
                    nextCheck = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
                }
                if (endReason.equals("running")) endReason = stopFile.exists() ? "host-stop-file" : "helper-deadline";
            }
        } catch (Exception failure) {
            if (endReason.equals("running") || endReason.equals("start-failed"))
                endReason = "exception-" + failure.getClass().getSimpleName();
            event("HELPER_FAILURE reason=" + endReason + " type=" + failure.getClass().getSimpleName());
            throw failure;
        } finally {
            event("HELPER_END reason=" + endReason);
            try {
                // Stop first: diagnostic dumps must not prolong an unsafe network.
                try {
                    Result stopped = new Result();
                    Object stopListener = Class.forName("android.net.IIntResultListener$Stub").getMethod("asInterface", IBinder.class).invoke(null, stopped);
                    stop.invoke(connector, ncm, "com.android.shell", null, stopListener);
                    stopped.done.await(10, TimeUnit.SECONDS);
                    System.out.println("STOP_RESULT=" + stopped.result);
                } finally {
                    if (car) {
                        try { AppReservation.main(new String[]{"release"}); }
                        finally { AppReservation.call("car-stop", null); }
                    }
                    monitor.sample();
                }
            } finally {
                try {
                    if (defaultChanged) {
                        command("svc", "usb", "setScreenUnlockedFunctions", "mtp");
                        event("USB_DEFAULT_RESTORED requested=mtp");
                    }
                } finally {
                    if (args[0].equals("watch") || car) command("svc", "usb", "setFunctions", "mtp");
                }
            }
        }
    }
}
