import android.content.Context;
import android.net.Uri;
import android.os.*;
import java.lang.reflect.*;

/** Registers an app-owned callback using existing shell permissions, not root. */
public final class AppReservation {
    static Bundle call(String method, String arg) throws Exception {
        String authority = "dev.mirrorlink.lab.reservation";
        Class<?> am = Class.forName("android.app.IActivityManager");
        Object service = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        Binder token = new Binder();
        Object holder = am.getMethod("getContentProviderExternal", String.class, int.class, IBinder.class, String.class).invoke(service, authority, 0, token, "mirrorlink-lab");
        if (holder == null) throw new IllegalStateException("Provider unavailable");
        try {
            Object provider = holder.getClass().getField("provider").get(holder);
            Class<?> sourceClass = Class.forName("android.content.AttributionSource");
            Class<?> builderClass = Class.forName("android.content.AttributionSource$Builder");
            Object builder = builderClass.getConstructor(int.class).newInstance(android.os.Process.myUid());
            builderClass.getMethod("setPackageName", String.class).invoke(builder, "com.android.shell");
            Object source = builderClass.getMethod("build").invoke(builder);
            return (Bundle)Class.forName("android.content.IContentProvider").getMethod("call", sourceClass, String.class, String.class, String.class, Bundle.class).invoke(provider, source, authority, method, arg, null);
        } finally {
            am.getMethod("removeContentProviderExternalAsUser", String.class, IBinder.class, int.class).invoke(service, authority, token, 0);
        }
    }
    public static void main(String[] args) throws Exception {
        if (args[0].equals("diagnose") || args[0].equals("start-probe") || args[0].equals("start-screen-probe") || args[0].equals("start-home-probe") || args[0].equals("start-unsigned-probe") || args[0].equals("start-legacy-version-probe") || args[0].equals("start-profile-probe") || args[0].equals("start-unqualified-probe") || args[0].equals("start-reference-probe") || args[0].equals("start-s6-probe") || args[0].equals("stop-probe") || args[0].equals("car-status") || args[0].equals("car-stop")) {
            Bundle result = call(args[0], args.length > 1 ? args[1] : null);
            System.out.println(result.getString("report")); return;
        }
        Class<?> api = Class.forName("android.net.IEthernetManager");
        Object handle = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "ethernet");
        Object service = Class.forName("android.net.IEthernetManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, handle);
        Method request = null;
        for (Method m : api.getMethods()) if (m.getName().equals("requestTetheredInterface")) request = m;
        Class<?> type = request.getParameterTypes()[0];
        Bundle bundle = call("callback", type.getName());
        Object callback = Class.forName(type.getName() + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, bundle.getBinder("callback"));
        if (args[0].equals("reserve")) request.invoke(service, callback);
        else if (args[0].equals("release")) api.getMethod("releaseTetheredInterface", type).invoke(service, callback);
        else throw new IllegalArgumentException("reserve | release | diagnose [local peer]");
        System.out.println("APP_RESERVATION=" + args[0] + " APP_PID=" + bundle.getInt("pid"));
    }
}
