package dev.mirrorlink.lab;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Static pixels only. RFB 3.7/3.8 and partial MirrorLink negotiation; not a complete implementation. */
public final class TestScreenServer implements AutoCloseable {
    public static final int WIDTH = 800, HEIGHT = 480;
    private final InetAddress address;
    private final Predicate<InetAddress> allowed;
    private final int readTimeoutMs;
    private final Consumer<String> log;
    private ServerSocket listener;
    private volatile Socket client;
    private volatile boolean running;
    private volatile boolean ready;
    private java.util.function.BooleanSupplier permitted = () -> true;
    public void setClientPermission(java.util.function.BooleanSupplier permitted) { this.permitted = permitted; }
    private java.util.function.IntSupplier displayedApp = () -> 1;
    public void setDisplayedApp(java.util.function.IntSupplier app) { displayedApp = app; }
    private java.util.function.BooleanSupplier navigationCapture=()->false;
    public void setNavigationCapture(java.util.function.BooleanSupplier selected){navigationCapture=selected;}
    private java.util.function.Supplier<PhoneFrames.Frame> frameSource = () -> null;
    public void setFrameSource(java.util.function.Supplier<PhoneFrames.Frame> source) { frameSource = source; }
    public interface PointerSink{void accept(int mask,int x,int y);}
    private PointerSink pointerSink=(mask,x,y)->{};
    private java.util.function.BooleanSupplier pointerAllowed=()->false;
    public void setPointerSink(java.util.function.BooleanSupplier allowed,PointerSink sink){pointerAllowed=allowed;pointerSink=sink;}
    private byte[] eventConfiguration(){byte[] events=new byte[28];byte[] lang={'e','n','I','N','e','n','I','N'};System.arraycopy(lang,0,events,0,8);if(pointerAllowed.getAsBoolean()){events[26]=1;events[27]=1;}return events;}
    private boolean referenceMode;
    public void setReferenceMode(boolean enabled) { referenceMode = enabled; }
    public boolean clientReady() { return ready; }
    public synchronized void disconnectClient() {
        ready = false;
        try { if (client != null) client.close(); } catch (IOException ignored) {}
    }
    private final ScheduledExecutorService expiry = Executors.newSingleThreadScheduledExecutor();
    public TestScreenServer(InetAddress address, Predicate<InetAddress> allowed, Consumer<String> log) {
        this(address,allowed,log,10000);
    }
    TestScreenServer(InetAddress address,Predicate<InetAddress> allowed,Consumer<String> log,int readTimeoutMs) {
        this.address=address;this.allowed=allowed;this.log=log;this.readTimeoutMs=readTimeoutMs;
    }
    public synchronized void start() throws IOException {
        try {
            listener = new ServerSocket(); listener.bind(new InetSocketAddress(address, 0), 1);
            running = true;
            if(SessionLimits.seconds()>0) expiry.schedule(this::close, SessionLimits.seconds(), TimeUnit.SECONDS);
            new Thread(this::accept, "static-rfb").start();
            log.accept("RFB_LISTEN port=" + port() + " static=800x480 lifetime="+SessionLimits.label()+" extensions=partial");
        } catch (IOException | RuntimeException e) { close(); throw e; }
    }
    public int port() { return listener.getLocalPort(); }
    public boolean active() { return running; }
    private void accept() {
        while (running) {
            try (Socket socket = listener.accept()) {
                client = socket;
                if (!running || !permitted.getAsBoolean() || !allowed.test(socket.getInetAddress())) continue;
                socket.setSoTimeout(readTimeoutMs); socket.setTcpNoDelay(true);
                log.accept("RFB_CONNECT peer=" + socket.getInetAddress().getHostAddress());
                serve(socket);
            } catch (IOException | RuntimeException e) {
                if (running) log.accept("RFB_END reason=" + e.getClass().getSimpleName());
            } finally { ready = false; client = null; }
        }
    }
    private static void skip(DataInputStream in, int n) throws IOException {
        byte[] b = new byte[Math.min(4096, n)];
        while (n > 0) { int k = Math.min(n, b.length); in.readFully(b, 0, k); n -= k; }
    }
    private static final class Format {
        int bytes = 4, red = 255, green = 255, blue = 255, rs = 16, gs = 8, bs = 0;
        boolean big;
        void read(DataInputStream in) throws IOException {
            int bits = in.readUnsignedByte(), depth = in.readUnsignedByte();
            int endian = in.readUnsignedByte(), trueColor = in.readUnsignedByte();
            red = in.readUnsignedShort(); green = in.readUnsignedShort(); blue = in.readUnsignedShort();
            rs = in.readUnsignedByte(); gs = in.readUnsignedByte(); bs = in.readUnsignedByte(); skip(in, 3);
            if ((bits != 16 && bits != 32) || depth < 1 || depth > bits || endian > 1 || trueColor != 1)
                throw new IOException("Unsupported pixel format");
            long mask = 0;
            int used = 0;
            int[] max = {red, green, blue}, shifts = {rs, gs, bs};
            for (int i = 0; i < 3; i++) {
                if (max[i] < 1 || (max[i] & (max[i] + 1)) != 0 || shifts[i] >= bits)
                    throw new IOException("Invalid color mask");
                long channel = ((long)max[i]) << shifts[i];
                if ((channel >>> bits) != 0 || (mask & channel) != 0) throw new IOException("Overlapping color mask");
                mask |= channel; used += Integer.bitCount(max[i]);
            }
            if (used > depth) throw new IOException("Invalid depth");
            bytes = bits / 8; big = endian == 1;
        }
    }
    private void serve(Socket socket) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        out.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII)); out.flush();
        byte[] version = new byte[12]; in.readFully(version);
        String selected = new String(version, StandardCharsets.US_ASCII);
        boolean legacy = selected.equals("RFB 003.007\n");
        if (!legacy && !selected.equals("RFB 003.008\n")) throw new IOException("RFB version");
        log.accept("RFB_VERSION selected=" + (legacy ? "3.7" : "3.8"));
        out.write(new byte[]{1, 1}); out.flush(); // None: this endpoint contains only generated test pixels.
        if (in.readUnsignedByte() != 1) throw new IOException("Security selection");
        if (!legacy) { out.writeInt(0); out.flush(); }
        in.readUnsignedByte(); // RFB3.7 None has no SecurityResult; shared flag follows.
        out.writeShort(WIDTH); out.writeShort(HEIGHT);
        out.write(new byte[]{32, 24, 0, 1, 0, (byte)255, 0, (byte)255, 0, (byte)255, 16, 8, 0, 0, 0, 0});
        byte[] name = (frameSource.get()==null ? "MirrorLink Lab - STATIC TEST ONLY" : "MirrorLink Lab - PHONE DISPLAY (view only)").getBytes(StandardCharsets.UTF_8);
        out.writeInt(name.length); out.write(name); out.flush();
        if (!permitted.getAsBoolean()) return;
        ready = true;
        log.accept("RFB_READY security=None captureSourceAvailable="+(frameSource.get()!=null));
        Format format = new Format(); int frames = 0, idlePeriods = 0, requests = 0;long lastRequest=0,lastDetailed=0;
        boolean mirror = false, displayReady = false, context = false, eventsReady = false;
        try {
        while (running && permitted.getAsBoolean()) {
            int type;
            try { type = in.readUnsignedByte(); }
            catch (java.net.SocketTimeoutException idle) {
                if(++idlePeriods<=2||idlePeriods%3==0)log.accept("RFB_WAITING_FOR_REQUEST idlePeriods="+idlePeriods+" frames="+frames+" requests="+requests+" "+PhoneFrames.metadata());
                continue; // Only between messages; partial-message timeouts still fail below.
            }
            switch (type) {
                case 0: skip(in, 3); format.read(in); log.accept("RFB_FORMAT bits=" + (format.bytes * 8)); break;
                case 2:
                    skip(in, 1); int count = in.readUnsignedShort();
                    if (count > 256) throw new IOException("Encoding count limit");
                    StringBuilder encodings = new StringBuilder();
                    for (int i = 0; i < count; i++) {
                        int encoding = in.readInt();
                        if (encoding == -523) mirror = true;
                        if (encoding == -524) context = true;
                        if (i < 24) encodings.append(i == 0 ? "" : ",").append(encoding);
                    }
                    log.accept("RFB_ENCODINGS count=" + count + " first=" + encodings);
                    if (mirror && !displayReady) {
                        if (referenceMode) {
                            out.write(ReferenceMirrorLinkWire.display(1,0));
                            extension(out,3,eventConfiguration());
                        } else extension(out, 1, new byte[]{1,3,0,0,0,1,0,1,0,1,0,1});
                        // RGB888 and RGB565 only; fixed framebuffer, square pixels, no scaling.
                        out.flush(); displayReady = true;
                        log.accept("ML_DISPLAY_SENT partial=true");
                    }
                    break;
                case 128:
                    int ext = in.readUnsignedByte(), length = in.readUnsignedShort();
                    // Read the entire bounded U16 payload, including future trailing fields.
                    byte[] payload = new byte[length]; in.readFully(payload);
                    log.accept("ML_EXTENSION type=" + ext + " bytes=" + length);
                    if(ext==16)log.accept(ReferenceMirrorLinkWire.framebufferBlockingDiagnostic(payload));
                    if (ext == 0) { extension(out, 0, new byte[0]); out.flush(); return; }
                    if (!mirror) throw new IOException("Unnegotiated extension");
                    if (ext == 2) {
                        if (!displayReady) throw new IOException("Unnegotiated client display");
                        ClientDisplay config;
                        try { config = parseClientDisplay(payload, referenceMode); }
                        catch (IOException invalid) { log.accept("ML_CLIENT_DISPLAY_REJECTED bytes="+length+" reason="+invalid.getMessage()); throw invalid; }
                        log.accept("ML_CLIENT_DISPLAY version="+config.major+"."+config.minor+" pixels="+config.width+"x"+config.height
                            +" bytes="+length+" shortCompatibility="+config.shortForm+" tailFields="+(config.shortForm?"absent":"present"));
                        byte[] events = eventConfiguration();
                        // No input capability is advertised for a static diagnostic screen.
                        if (!referenceMode) extension(out, 3, events); out.flush();
                    } else if (ext == 4) {
                        if (length < 28 || !displayReady) throw new IOException("Invalid client events");
                        eventsReady = true;
                        log.accept("ML_EVENTS_RECEIVED inputInjection=false");
                    } else if (referenceMode && ext == 12) {
                        if (length < 4) throw new IOException("Invalid device status request");
                        // Report unknown values, never echo a request as trusted phone state.
                        out.write(ReferenceMirrorLinkWire.unknownStatus()); out.flush();
                        log.accept("ML_REFERENCE_STATUS unknown=true");
                    } else if (ext == 6 || ext == 12 || ext == 14 || ext == 16 || ext == 18) {
                        // Cannot fulfill control/attestation or blocking yet. Explicitly end,
                        // rather than pretend success or continue sending blocked pixels.
                        log.accept("ML_SESSION_STOP unsupportedRequest=" + ext);
                        extension(out, 0, new byte[0]); out.flush(); return;
                    } else log.accept("ML_EXTENSION_IGNORED type=" + ext);
                    break;
                case 3:
                    if (mirror && (!eventsReady || !displayReady)) {
                        log.accept("ML_SESSION_STOP incompleteConfiguration=true");
                        extension(out, 0, new byte[0]); out.flush(); return;
                    }
                    boolean incremental=in.readUnsignedByte()!=0; int x = in.readUnsignedShort(), y = in.readUnsignedShort();
                    int w = in.readUnsignedShort(), h = in.readUnsignedShort();
                    PhoneFrames.Frame phone = frameSource.get();
                    long requestAt=System.nanoTime(),gap=lastRequest==0?0:(requestAt-lastRequest)/1000000;lastRequest=requestAt;requests++;
                    boolean detailed=requests<=5||requests%100==0||requestAt-lastDetailed>5000000000L;
                    if(detailed){lastDetailed=requestAt;log.accept("RFB_UPDATE_REQUEST n="+requests+" incremental="+incremental+" region="+x+","+y+","+w+","+h+" gapMs="+gap+" source="+(phone==null?"generated":"phone")+" captureFrame="+(phone==null?-1:phone.number)+" captureAgeMs="+(phone==null?-1:Math.max(0,(requestAt-phone.capturedAt)/1000000)));}
                    // RFC 6143: Raw remains permitted even when omitted from SetEncodings.
                    w = Math.max(0, Math.min(w, WIDTH - x)); h = Math.max(0, Math.min(h, HEIGHT - y));
                    out.writeByte(0); out.writeByte(0); out.writeShort(w > 0 && h > 0 ? (mirror && context ? 2 : 1) : 0);
                    if (w > 0 && h > 0 && mirror && context) {
                        out.writeShort(0); out.writeShort(0); out.writeShort(WIDTH); out.writeShort(HEIGHT); out.writeInt(-524);
                        boolean navigation=phone!=null&&displayedApp.getAsInt()==17&&navigationCapture.getAsBoolean();
                        int contextApp=phone==null?displayedApp.getAsInt():navigation?17:0;
                        int category=phone!=null?(navigation?0x00050000:0):displayedApp.getAsInt()==2?0x00010001:0xF0000001;
                        out.writeInt(contextApp); out.writeShort(0); out.writeShort(0); // no trusted provenance
                        out.writeInt(category); out.writeInt(navigation?0x00000010:0); out.writeInt(0);
                        if(detailed)log.accept("RFB_CONTEXT appId="+contextApp+" appCategory="+category+" navigation="+navigation+" trust=unknown");
                    }
                    if (w > 0 && h > 0) {
                        out.writeShort(x); out.writeShort(y); out.writeShort(w); out.writeShort(h); out.writeInt(0);
                        byte[] row = new byte[w * format.bytes];
                        int currentApp=displayedApp.getAsInt();
                        for (int yy = y; yy < y + h; yy++) {
                            int pos = 0;
                            for (int xx = x; xx < x + w; xx++) {
                                int rgb;
                                if(phone!=null)rgb=phone.rgb(xx,yy);
                                else if(currentApp==2)rgb=LabStatusScreen.rgb(xx,yy);
                                else {int bar=xx*8/WIDTH,shade=((xx/40+yy/40)&1)==0?255:150;rgb=((bar&4)!=0?shade<<16:0)|((bar&2)!=0?shade<<8:0)|((bar&1)!=0?shade:0);}
                                int r=(rgb>>>16)&255,g=(rgb>>>8)&255,b=rgb&255;
                                long pixel = ((long)(r * format.red / 255) << format.rs)
                                    | ((long)(g * format.green / 255) << format.gs) | ((long)(b * format.blue / 255) << format.bs);
                                for (int k = 0; k < format.bytes; k++) row[pos++] = (byte)(pixel >>> (8 * (format.big ? format.bytes - k - 1 : k)));
                            }
                            out.write(row);
                        }
                    }
                    out.flush(); if(detailed)log.accept("RFB_UPDATE_SENT n="+requests+" writeMs="+((System.nanoTime()-requestAt)/1000000)); if (++frames <= 5 || frames % 100 == 0) log.accept("RFB_FRAME n=" + frames + " rect=" + w + "x" + h + " source=" + (phone == null ? "generated" : "phone")); break;
                case 4: skip(in, 7); break; // Consume only; never inject into the phone.
                case 5: int mask=in.readUnsignedByte(),px=in.readUnsignedShort(),py=in.readUnsignedShort();if(frameSource.get()!=null&&pointerAllowed.getAsBoolean())pointerSink.accept(mask,px,py);break;
                case 6:
                    skip(in, 3); long clipboardLength = Integer.toUnsignedLong(in.readInt());
                    if (clipboardLength > 4096) throw new IOException("Clipboard limit");
                    skip(in, (int)clipboardLength); break; // No clipboard access.
                default: log.accept("RFB_UNSUPPORTED_MESSAGE type=" + type); throw new IOException("Unknown message");
            }
        }
        } finally { log.accept("RFB_SESSION_SUMMARY frames="+frames+" requests="+requests+" idlePeriods="+idlePeriods+" lastRequestAgeMs="+(lastRequest==0?-1:Math.max(0,(System.nanoTime()-lastRequest)/1000000))+" "+PhoneFrames.metadata()); }
    }
    static final class ClientDisplay {
        final int major,minor,width,height; final boolean shortForm;
        ClientDisplay(int major,int minor,int width,int height,boolean shortForm) {
            this.major=major;this.minor=minor;this.width=width;this.height=height;this.shortForm=shortForm;
        }
    }
    static ClientDisplay parseClientDisplay(byte[] payload,boolean reference)throws IOException {
        if(payload.length<14)throw new IOException("core-too-short");
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(payload));
        int major=in.readUnsignedByte(),minor=in.readUnsignedByte();
        if(major!=1||minor>3)throw new IOException("unsupported-version");
        boolean shortForm=payload.length==14;
        if(shortForm&&(!reference||minor>1))throw new IOException("short-form-not-enabled");
        if(!shortForm&&payload.length<22)throw new IOException("partial-tail");
        in.readUnsignedShort();int width=in.readUnsignedShort(),height=in.readUnsignedShort();
        in.readUnsignedShort();in.readUnsignedShort();in.readUnsignedShort();
        // The deprecated pixel-format/resize fields are absent in the observed short form.
        // All framing bytes were already consumed; no padding or invented capabilities.
        return new ClientDisplay(major,minor,width,height,shortForm);
    }
    private static void extension(DataOutputStream out, int type, byte[] payload) throws IOException {
        out.writeByte(128); out.writeByte(type); out.writeShort(payload.length); out.write(payload);
    }
    public synchronized void close() {
        boolean wasRunning = running; running = false; expiry.shutdownNow();
        try { if (listener != null) listener.close(); } catch (IOException ignored) {}
        try { if (client != null) client.close(); } catch (IOException ignored) {}
        if (wasRunning) log.accept("RFB_STOP");
    }
}
