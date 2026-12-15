package dev.mirrorlink.lab;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

public final class TestScreenTest {
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    static String soap(String action, String args) {
        return "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body><u:" + action
            + " xmlns:u=\"" + Protocol.APP + "\">" + args + "</u:" + action + "></s:Body></s:Envelope>";
    }
    static Protocol.Reply call(Protocol p, String action, String args) {
        return p.control(Protocol.APP, Protocol.APP + "#" + action, soap(action, args));
    }
    static DataInputStream handshake(Socket s) throws Exception { return handshake(s, false); }
    static DataInputStream handshake(Socket s, boolean legacy) throws Exception { return handshake(s,legacy,false); }
    static DataInputStream handshake(Socket s, boolean legacy, boolean capture) throws Exception {
        s.setSoTimeout(3000);
        DataInputStream in = new DataInputStream(s.getInputStream());
        DataOutputStream out = new DataOutputStream(s.getOutputStream());
        byte[] version = new byte[12]; in.readFully(version);
        check(new String(version, StandardCharsets.US_ASCII).equals("RFB 003.008\n"), "version");
        out.write(legacy ? "RFB 003.007\n".getBytes(StandardCharsets.US_ASCII) : version); check(in.readUnsignedByte() == 1 && in.readUnsignedByte() == 1, "security offer");
        out.writeByte(1); if (!legacy) check(in.readInt() == 0, "security result"); out.writeByte(1);
        check(in.readUnsignedShort() == 800 && in.readUnsignedShort() == 480, "dimensions");
        byte[] format = new byte[16]; in.readFully(format);
        check(format[0] == 32 && format[1] == 24, "default format");
        int length = in.readInt(); check(length > 0 && length < 100, "name length");
        byte[] name = new byte[length]; in.readFully(name);
        check(new String(name, StandardCharsets.UTF_8).contains(capture ? "PHONE DISPLAY (view only)" : "STATIC TEST ONLY"), "honest name");
        return in;
    }
    static byte[] frame(Socket s, DataInputStream in, int x, int y, int w, int h, int bytes) throws Exception {
        DataOutputStream out = new DataOutputStream(s.getOutputStream());
        out.writeByte(3); out.writeByte(0); out.writeShort(x); out.writeShort(y); out.writeShort(w); out.writeShort(h);
        check(in.readUnsignedByte() == 0 && in.readUnsignedByte() == 0, "frame header");
        int rects = in.readUnsignedShort();
        int width = Math.max(0, Math.min(w, 800-x)), height = Math.max(0, Math.min(h, 480-y));
        check(rects == (width > 0 && height > 0 ? 1 : 0), "rectangle count");
        if (rects == 0) return new byte[0];
        check(in.readUnsignedShort() == x && in.readUnsignedShort() == y, "rectangle origin");
        check(in.readUnsignedShort() == width && in.readUnsignedShort() == height && in.readInt() == 0, "raw geometry");
        byte[] pixels = new byte[width * height * bytes]; in.readFully(pixels); return pixels;
    }
    public static void main(String[] args) throws Exception {
        Protocol p = new Protocol("test"); AtomicReference<String> uri = new AtomicReference<>(); p.setDisplay(uri::get);
        String list = "<ProfileID>0</ProfileID><AppListingFilter>*</AppListingFilter>";
        check(call(p, "GetApplicationList", list).body.contains("&lt;appList/&gt;"), "inactive not advertised");
        InetAddress loop = InetAddress.getByName("127.0.0.1");
        int port;
        try (TestScreenServer server = new TestScreenServer(loop, InetAddress::isLoopbackAddress, System.out::println)) {
            server.start(); port = server.port(); uri.set("VNC://127.0.0.1:" + port);
            String listing = Protocol.xml(call(p, "GetApplicationList", list).body).getElementsByTagName("AppListing").item(0).getTextContent();
            org.w3c.dom.Document listed = Protocol.xml(listing);
            String listingNS = "urn:schemas-upnp-org:tmapplicationserver:applist-1-0";
            check(listed.getElementsByTagNameNS(listingNS, "resourceStatus").item(0).getTextContent().equals("free"), "schema resourceStatus enumeration is case-sensitive");
            check(listed.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature").getLength()==1 && listing.contains("dummy self-signed certificate"), "dummy signature experiment remains explicit");
            check(listing.contains("0xF0000001") && listing.contains("<protocolID>VNC"), "VNC listing");
            check(call(p, "GetApplicationList", list.replace("*", "protocolId=&quot;DAP&quot;")).body.contains("&lt;appList/&gt;"), "no fake DAP");
            check(call(p, "GetApplicationList", list.replace("*", "protocolId=&quot;vnc&quot;,appCategory=&quot;0xf0000001&quot;")).body.contains("0xF0000001"), "case-insensitive combined filter");
            check(call(p, "GetApplicationList", list.replace("*", "appID=&quot;0x2&quot;")).body.contains("&lt;appList/&gt;"), "unknown ID filtered");
            check(call(p, "GetApplicationList", list.replace("*", "remotingInfo@protocolID=&quot;DAP&quot;")).body.contains("&lt;appList/&gt;"), "hierarchical DAP filter does not return VNC");
            check(call(p, "GetApplicationList", list.replace("*", "protocolId=&quot;*&quot;,appInfo@appCategory=&quot;0xF0000001&quot;")).body.contains("<AppListing>&lt;appList xmlns="), "wildcard/qualified category filter matches VNC");
            String launch = "<ProfileID>0</ProfileID><AppID>0x1</AppID>";
            check(call(p, "LaunchApplication", launch).body.contains(uri.get()), "real launch URI");
            check(call(p, "LaunchApplication", launch.replace("0x1", "0x2")).status == 500, "unknown launch rejected");
            check(call(p, "LaunchApplication", launch.replace("<ProfileID>0", "<ProfileID>1")).status == 500, "unknown profile rejected");
            Protocol.xml(p.scpd(false)); check(p.scpd(false).contains("LaunchApplication"), "launch described");
            try (Socket socket = new Socket(loop, port)) {
                DataInputStream in = handshake(socket);
                socket.getOutputStream().write(new byte[]{2,0,0,1,0,0,0,16}); // Raw fallback despite another preference
                byte[] pixels = frame(socket, in, 0, 0, 800, 480, 4);
                int offset = 720 * 4; check(pixels[offset] == (byte)255 && pixels[offset+1] == (byte)255 && pixels[offset+2] == (byte)255, "known white bar pixel");
                check(frame(socket, in, 900, 500, 65535, 65535, 4).length == 0, "out-of-bounds clamped");
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                out.write(new byte[]{0,0,0,0,16,16,1,1,0,31,0,63,0,31,11,5,0,0,0,0});
                pixels = frame(socket, in, 720, 0, 1, 1, 2);
                check(pixels[0] == (byte)255 && pixels[1] == (byte)255, "RGB565 big endian");
                out.write(new byte[]{0,0,0,0,16,16,0,1,0,31,0,63,0,31,11,5,0,0,0,0});
                pixels = frame(socket, in, 400, 0, 1, 1, 2);
                check(pixels[0] == 0 && pixels[1] == (byte)248, "RGB565 little endian red");
                // Key/pointer/cut text are consumed without losing framing.
                out.write(new byte[]{4,1,0,0,0,0,0,65,5,1,0,1,0,2,6,0,0,0,0,0,0,3,65,66,67});
                frame(socket, in, 0, 0, 1, 1, 2);
                out.write(new byte[]{2,0,1,1}); // encoding count 257 must close
                check(in.read() == -1, "oversized encodings rejected");
            }
            try (Socket socket = new Socket(loop, port)) {
                DataInputStream in = handshake(socket);
                socket.getOutputStream().write(new byte[]{6,0,0,0,0,1,0,0});
                check(in.read() == -1, "oversized clipboard rejected");
            }
            try (Socket socket = new Socket(loop, port)) {
                DataInputStream in = handshake(socket, true);
                frame(socket, in, 0, 0, 1, 1, 4); // 3.7 None security framing
            }
            try (Socket socket = new Socket(loop, port)) {
                DataInputStream in = handshake(socket);
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                out.writeByte(2); out.writeByte(0); out.writeShort(2); out.writeInt(-523); out.writeInt(-524);
                check(in.readUnsignedByte()==128 && in.readUnsignedByte()==1 && in.readUnsignedShort()==12, "display extension");
                byte[] config = new byte[12]; in.readFully(config);
                check(config[0]==1 && config[1]==3 && config[8]==0 && config[9]==1 && config[10]==0 && config[11]==1, "pixel masks");
                out.writeByte(128); out.writeByte(2); out.writeShort(24); // future trailing bytes
                out.write(new byte[]{1,0,0,0,3,32,1,(byte)224,0,0,0,0,0,0,0,1,0,1,0,0,0,0,99,98});
                check(in.readUnsignedByte()==128 && in.readUnsignedByte()==3 && in.readUnsignedShort()==28, "event config");
                byte[] events = new byte[28]; in.readFully(events);
                for (int i=8;i<28;i++) check(events[i]==0, "no fake input support");
                out.write(new byte[]{(byte)128,4,0,28}); out.write(new byte[28]);
                out.write(new byte[]{(byte)128,(byte)250,0,3,1,2,3}); // ignored future extension
                out.write(new byte[]{3,0,0,0,0,0,0,1,0,1});
                check(in.readUnsignedByte()==0 && in.readUnsignedByte()==0 && in.readUnsignedShort()==2, "context plus pixels");
                check(in.readUnsignedShort()==0 && in.readUnsignedShort()==0 && in.readUnsignedShort()==800 && in.readUnsignedShort()==480 && in.readInt()==-524, "context geometry");
                check(in.readInt()==1 && in.readUnsignedShort()==0 && in.readUnsignedShort()==0, "untrusted matching app ID");
                check(in.readInt()==0xF0000001 && in.readInt()==0 && in.readInt()==0, "context categories");
                byte[] raw = new byte[16]; in.readFully(raw); // 12-byte raw header + 4 pixel bytes
                out.write(new byte[]{(byte)128,16,0,0});
                check(in.readUnsignedByte()==128 && in.readUnsignedByte()==0 && in.readUnsignedShort()==0 && in.read()==-1, "stop on blocking instead of ignoring");
            }
            try (Socket socket = new Socket(loop, port)) {
                DataInputStream in = handshake(socket); server.close(); check(in.read() == -1, "close active socket");
            }
            uri.set(null); check(call(p, "GetApplicationList", list).body.contains("&lt;appList/&gt;"), "no stale listing");
        }
        try (Socket ignored = new Socket(loop, port)) { throw new AssertionError("listener remained open"); }
        catch (ConnectException expected) {}
        try (TestScreenServer denied = new TestScreenServer(loop, peer -> false, message -> {})) {
            denied.start(); try (Socket s = new Socket(loop, denied.port())) { s.setSoTimeout(3000); check(s.getInputStream().read() == -1, "peer denied"); }
        }
        System.out.println("Static RFB and launch tests passed");
    }
}
