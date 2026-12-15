import java.lang.reflect.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.net.InetAddress;

/** ADB-shell-only experiment. Uses the shell's existing system permissions.
 * Does not request root, alter boot images or persist USB settings.
 */
public final class UsbNetworkHelper {
    private static Object service;
    private static Class<?> api;
    private static Object call(String method, Class<?>[] types, Object... args) throws Exception {
        try { return api.getMethod(method, types).invoke(service, args); }
        catch (InvocationTargetException e) { throw new Exception(e.getCause()); }
    }
    public static void main(String[] args) throws Exception {
        Class<?> binder = Class.forName("android.os.IBinder");
        Object handle = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "network_management");
        api = Class.forName("android.os.INetworkManagementService");
        service = Class.forName("android.os.INetworkManagementService$Stub").getMethod("asInterface", binder).invoke(null, handle);
        if (args.length == 0 || args[0].equals("list")) {
            System.out.println(Arrays.toString((String[])call("listInterfaces", new Class<?>[0]))); return;
        }
        if (args.length < 2 || !args[1].matches("(usb|ncm|rndis)[0-9]+")) throw new IllegalArgumentException("USB interface required");
        String name = args[1];
        Object config = call("getInterfaceConfig", new Class<?>[]{String.class}, name);
        System.out.println("BEFORE " + name + " " + config);
        if (args[0].equals("inspect")) return;
        boolean addressOnly = args[0].equals("address-only");
        if (args.length != 3 || (!args[0].equals("probe") && !addressOnly)) throw new IllegalArgumentException("probe | address-only USB_INTERFACE ADDRESS");
        if (!addressOnly && !args[2].equals("169.254.77.1/16")) throw new IllegalArgumentException("Probe uses link-local test address only");
        if (addressOnly && (!args[2].matches("10\\.[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}/24") || !InetAddress.getByName(args[2].split("/")[0]).isSiteLocalAddress())) throw new IllegalArgumentException("Address-only test requires reported private 10/8 IPv4 with /24 prefix");
        Class<?> configClass = Class.forName("android.net.InterfaceConfiguration");
        Class<?> linkClass = Class.forName("android.net.LinkAddress");
        Object previousAddress = configClass.getMethod("getLinkAddress").invoke(config);
        boolean previouslyUp = (Boolean)configClass.getMethod("hasFlag", String.class).invoke(config, "up");
        if (previousAddress != null && !previousAddress.toString().startsWith("0.0.0.0/")) throw new IllegalStateException("Refusing to replace an existing IP configuration");
        boolean localNetworkAdded = false;
        try {
            Object link = linkClass.getConstructor(String.class).newInstance(args[2]);
            configClass.getMethod("setLinkAddress", linkClass).invoke(config, link);
            configClass.getMethod("setInterfaceUp").invoke(config);
            call("setInterfaceConfig", new Class<?>[]{String.class, configClass}, name, config);
            if (!addressOnly) {
            Class<?> prefixClass = Class.forName("android.net.IpPrefix");
            Object prefix = prefixClass.getConstructor(String.class).newInstance("169.254.0.0/16");
            Object route = Class.forName("android.net.RouteInfo").getConstructor(prefixClass, InetAddress.class, String.class, int.class).newInstance(prefix, null, name, 1);
            call("addInterfaceToLocalNetwork", new Class<?>[]{String.class, List.class}, name, Collections.singletonList(route));
            localNetworkAdded = true;
            }
            System.out.println("READY " + name + " " + args[2]); System.out.flush();
            Thread.sleep(addressOnly ? 30000 : 90000);
        } finally {
            try {
                if (localNetworkAdded) call("removeInterfaceFromLocalNetwork", new Class<?>[]{String.class}, name);
            } finally {
                configClass.getMethod("setLinkAddress", linkClass).invoke(config, previousAddress);
                configClass.getMethod(previouslyUp ? "setInterfaceUp" : "setInterfaceDown").invoke(config);
                call("setInterfaceConfig", new Class<?>[]{String.class, configClass}, name, config);
                System.out.println("RESTORED " + name + " " + config);
            }
        }
    }
}
