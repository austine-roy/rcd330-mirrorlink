import android.os.IBinder;
import android.os.Binder;
import android.os.Parcel;
import java.lang.reflect.*;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import android.os.Parcelable;

/** One-shot shell diagnostic; caller must restore the original enabled state. */
public final class EthernetControl {
    public static void main(String[] args) throws Exception {
        Object handle = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "ethernet");
        Class<?> api = Class.forName("android.net.IEthernetManager");
        Object service = Class.forName("android.net.IEthernetManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, handle);
        if (args.length == 0 || args[0].equals("inspect")) {
            for (Method m : api.getMethods()) if (m.getName().toLowerCase().contains("ethernet") || m.getName().contains("Tethered")) System.out.println(m);
        } else if (args[0].equals("enable") || args[0].equals("disable")) {
            try { api.getMethod("setEthernetEnabled", boolean.class).invoke(service, args[0].equals("enable")); }
            catch (InvocationTargetException e) { throw new Exception(e.getCause()); }
            System.out.println("ETHERNET_REQUEST=" + args[0]);
        } else if (args[0].equals("static") || args[0].equals("restore")) {
            Class<?> ipClass = Class.forName("android.net.IpConfiguration");
            Method set = api.getMethod("setConfiguration", String.class, ipClass);
            File backup = new File("/data/local/tmp/mirrorlink-ethernet-ipconfig.bin");
            if (args[0].equals("restore")) {
                if (!backup.exists()) { System.out.println("NO_IPCONFIG_BACKUP"); return; }
                byte[] bytes;
                try (FileInputStream in = new FileInputStream(backup)) { bytes = new byte[(int)backup.length()]; if (in.read(bytes) != bytes.length) throw new IllegalStateException("Incomplete backup"); }
                Parcel parcel = Parcel.obtain();
                try {
                    parcel.unmarshall(bytes, 0, bytes.length); parcel.setDataPosition(0);
                    Object config = ((Parcelable.Creator<?>)ipClass.getField("CREATOR").get(null)).createFromParcel(parcel);
                    set.invoke(service, "usb0", config); backup.delete(); System.out.println("IPCONFIG_RESTORED");
                } finally { parcel.recycle(); }
                return;
            }
            if (args.length != 2 || !args[1].matches("10\\.[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}/24")) throw new IllegalArgumentException("Private reported IPv4/24 required");
            if (backup.exists()) throw new IllegalStateException("Restore prior configuration before another test");
            Object original = api.getMethod("getConfiguration", String.class).invoke(service, "usb0");
            Parcel parcel = Parcel.obtain();
            try {
                ((Parcelable)original).writeToParcel(parcel, 0);
                try (FileOutputStream out = new FileOutputStream(backup)) { out.write(parcel.marshall()); }
            } finally { parcel.recycle(); }
            boolean applied = false;
            try {
                Class<?> link = Class.forName("android.net.LinkAddress");
                Class<?> staticClass = Class.forName("android.net.StaticIpConfiguration");
                Class<?> staticBuilder = Class.forName("android.net.StaticIpConfiguration$Builder");
                Object sb = staticBuilder.getConstructor().newInstance();
                staticBuilder.getMethod("setIpAddress", link).invoke(sb, link.getConstructor(String.class).newInstance(args[1]));
                Object staticConfig = staticBuilder.getMethod("build").invoke(sb);
                Class<?> ipBuilder = Class.forName("android.net.IpConfiguration$Builder");
                Object ib = ipBuilder.getConstructor().newInstance();
                ipBuilder.getMethod("setStaticIpConfiguration", staticClass).invoke(ib, staticConfig);
                set.invoke(service, "usb0", ipBuilder.getMethod("build").invoke(ib)); applied = true;
                System.out.println("STATIC_READY " + args[1]); System.out.flush();
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(45);
                while (System.nanoTime() < deadline && !new File("/data/local/tmp/mirrorlink-static.stop").exists()) Thread.sleep(500);
            } catch (InvocationTargetException e) { System.out.println("STATIC_DENIED " + e.getCause()); }
            finally {
                if (applied) { set.invoke(service, "usb0", original); System.out.println("IPCONFIG_RESTORED"); }
                backup.delete();
            }
        } else if (args[0].equals("reserve")) {
            Method request = null;
            for (Method method : api.getMethods()) if (method.getName().equals("requestTetheredInterface")) request = method;
            if (request == null) throw new IllegalStateException("No reservation API");
            Class<?> callbackType = request.getParameterTypes()[0];
            String descriptor = callbackType.getName();
            Binder callback = new Binder() {
                @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                    if (code == IBinder.INTERFACE_TRANSACTION) { if (reply != null) reply.writeString(descriptor); return true; }
                    data.enforceInterface(descriptor);
                    System.out.println("RESERVATION_CALLBACK=" + code); System.out.flush(); return true;
                }
            };
            Object proxy = Class.forName(descriptor + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, callback);
            boolean reserved = false;
            try {
                request.invoke(service, proxy); reserved = true;
                System.out.println("RESERVATION_ACCEPTED"); System.out.flush();
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(90);
                while (System.nanoTime() < deadline && !new File("/data/local/tmp/mirrorlink-ethernet.stop").exists()) Thread.sleep(500);
            } catch (InvocationTargetException e) {
                System.out.println("RESERVATION_DENIED " + e.getCause());
            } finally {
                if (reserved) {
                    api.getMethod("releaseTetheredInterface", callbackType).invoke(service, proxy);
                    System.out.println("RESERVATION_RELEASED");
                }
            }
        } else throw new IllegalArgumentException("inspect | enable | disable | reserve");
    }
}
