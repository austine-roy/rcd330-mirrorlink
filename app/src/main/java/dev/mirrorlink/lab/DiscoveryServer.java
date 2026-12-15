package dev.mirrorlink.lab;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Bounded HTTP/SOAP and SSDP probe on one explicitly selected local interface. */
public final class DiscoveryServer implements AutoCloseable {
    private final Protocol protocol;
    private final InetAddress address;
    private final NetworkInterface network;
    private final Consumer<String> log;
    private final int requestedPort;
    private final ScheduledThreadPoolExecutor announcements = new ScheduledThreadPoolExecutor(1);
    private final ThreadPoolExecutor clients = new ThreadPoolExecutor(2, 4, 10, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
    private final Set<Socket> openClients = Collections.synchronizedSet(new HashSet<>());
    private final String probeId = UUID.randomUUID().toString().substring(0, 8);
    private final java.util.concurrent.atomic.AtomicLong requests = new java.util.concurrent.atomic.AtomicLong();
    private final ThreadLocal<Long> requestId = new ThreadLocal<>();
    private volatile boolean running;
    private ServerSocket http;
    private MulticastSocket ssdp;
    private String location;
    private TestScreenServer screen;
    private EventSubscriptions events;
    private final boolean staticScreen;
    public DiscoveryServer(String uuid, NetworkInterface network, InetAddress address, int port, Consumer<String> log) {
        this(uuid, network, address, port, log, false);
    }
    public DiscoveryServer(String uuid, NetworkInterface network, InetAddress address, int port, Consumer<String> log, boolean staticScreen) {
        this(uuid,network,address,port,log,staticScreen,false);
    }
    public DiscoveryServer(String uuid, NetworkInterface network, InetAddress address, int port, Consumer<String> log, boolean staticScreen, boolean homeListing) {
        this(uuid,network,address,port,log,staticScreen,homeListing,false);
    }
    public DiscoveryServer(String uuid, NetworkInterface network, InetAddress address, int port, Consumer<String> log, boolean staticScreen, boolean homeListing, boolean unsignedListing) {
        this(uuid,network,address,port,log,staticScreen,homeListing,unsignedListing,false);
    }
    public DiscoveryServer(String uuid, NetworkInterface network, InetAddress address, int port, Consumer<String> log, boolean staticScreen, boolean homeListing, boolean unsignedListing, boolean implicitLegacyVersion) {
        this(uuid,network,address,port,log,staticScreen,homeListing,unsignedListing,implicitLegacyVersion,false);
    }
    public DiscoveryServer(String uuid, NetworkInterface network, InetAddress address, int port, Consumer<String> log, boolean staticScreen, boolean homeListing, boolean unsignedListing, boolean implicitLegacyVersion, boolean profileListing) {
        this(uuid,network,address,port,log,staticScreen,homeListing,unsignedListing,implicitLegacyVersion,profileListing,false);
    }
    public DiscoveryServer(String uuid, NetworkInterface network, InetAddress address, int port, Consumer<String> log, boolean staticScreen, boolean homeListing, boolean unsignedListing, boolean implicitLegacyVersion, boolean profileListing, boolean unqualifiedListing) {
        if (unqualifiedListing && (!staticScreen || !profileListing || homeListing || unsignedListing || implicitLegacyVersion)) throw new IllegalArgumentException("Unqualified experiment requires isolated signed profile0 listing");
        this.staticScreen = staticScreen;
        this.protocol = new Protocol(uuid); this.protocol.setImplicitLegacyVersion(implicitLegacyVersion); this.protocol.setHomeListing(homeListing); this.protocol.setProfileListing(profileListing); this.protocol.setUnqualifiedListing(unqualifiedListing); this.protocol.setUnsignedListing(unsignedListing); this.network = network; this.address = address;
        this.requestedPort = port; this.log = message -> log.accept("PROBE=" + probeId + " " + message);
        this.protocol.setDiagnostics(message -> this.log.accept(message + " id=" + requestId.get()));
    }
    private boolean referenceMode;
    private IdleRtpServer idleRtp;
    private java.util.function.BooleanSupplier touchAllowed=()->false;private TestScreenServer.PointerSink touchSink=(m,x,y)->{};
    public void setTouchSink(java.util.function.BooleanSupplier allowed,TestScreenServer.PointerSink sink){touchAllowed=allowed;touchSink=sink;}
    public synchronized void enableReferenceMode() {
        if (running || !staticScreen) throw new IllegalStateException("Reference mode requires idle generated-screen server");
        referenceMode = true; protocol.setReferenceMode();
    }
    public synchronized void enableS6AudioHome() {
        enableReferenceMode(); protocol.setS6AudioHome();
        idleRtp = new IdleRtpServer(address,log);protocol.setIdleRtp(idleRtp);
        log.accept("LISTING_EXPERIMENT s6-audio-home RTP_IDLE_HANDSHAKE=true audioCapture=false certified=false");
    }
    public void setLgBridge(java.util.function.BooleanSupplier available,java.util.function.IntPredicate launch){protocol.setLgBridge(available,launch);}
    public void setHeadunitLauncher(java.util.function.BooleanSupplier enabled,java.util.function.IntPredicate launch){protocol.setHeadunitLauncher(enabled,launch);}
    public void setGalaxyS6Identity(boolean enabled){protocol.setGalaxyS6Identity(enabled);}
    public void setAndroidAutoBridge(java.util.function.BooleanSupplier available,java.util.function.BooleanSupplier ready){protocol.setAndroidAutoBridge(available,ready);}
    public synchronized void start() throws IOException {
        try {
            http = new ServerSocket(); http.setReuseAddress(true); http.bind(new InetSocketAddress(requestedPort), 8);
            location = "http://" + address.getHostAddress() + ":" + http.getLocalPort() + "/tmserverdevice.xml";
            ssdp = new MulticastSocket(null); ssdp.setReuseAddress(true); ssdp.bind(new InetSocketAddress(1900));
            ssdp.setTimeToLive(2); ssdp.setNetworkInterface(network);
            ssdp.joinGroup(new InetSocketAddress("239.255.255.250", 1900), network);
            if (staticScreen) {
                screen = new TestScreenServer(address, peer -> {
                    try { return localPeer(peer); } catch (SocketException e) { return false; }
                }, log);
                screen.setReferenceMode(referenceMode);
                if (referenceMode && network.getName().equals("usb0") && address.getHostAddress().equals("192.168.7.2")) {screen.setFrameSource(PhoneFrames::snapshot);screen.setPointerSink(touchAllowed,touchSink);}
                screen.setClientPermission(protocol::isLaunched);
                screen.setDisplayedApp(protocol::displayedAppId);
                screen.setNavigationCapture(protocol::navigationCapture);
                screen.start();
                protocol.setLifecycle(screen::disconnectClient, screen::clientReady);
                protocol.setDisplay(() -> screen.active() ? "VNC://" + address.getHostAddress() + ":" + screen.port() : null);
            }
            events = new EventSubscriptions(address, protocol::eventState, log);
            running = true;
            new Thread(this::httpLoop, "probe-http").start(); new Thread(this::ssdpLoop, "probe-ssdp").start();
            announcements.scheduleAtFixedRate(() -> announce(true), 0, 45, TimeUnit.SECONDS);
            log.accept("LISTENING " + network.getName() + " " + location);
            log.accept(staticScreen ? "Lab display: generated by default, optional consented capture/playback/touch. No device attestation or full MirrorLink conformance." : "Discovery only. No VNC, audio, attestation or USB configuration.");
        } catch (IOException | RuntimeException e) { close(); throw e; }
    }
    public int port() { return http.getLocalPort(); }
    private boolean localPeer(InetAddress peer) throws SocketException {
        if (peer.isLoopbackAddress()) return true; // ADB-forward/local lab diagnostics.
        byte[] p = peer.getAddress(), a = address.getAddress();
        if (p.length != 4 || a.length != 4) return false;
        for (InterfaceAddress ia : network.getInterfaceAddresses()) {
            if (!ia.getAddress().equals(address)) continue;
            int bits = ia.getNetworkPrefixLength();
            if (bits < 0 || bits > 32) return false;
            for (int i = 0; i < 4; i++) {
                int take = Math.max(0, Math.min(8, bits - 8 * i));
                int mask = (0xff << (8 - take)) & 0xff;
                if ((p[i] & mask) != (a[i] & mask)) return false;
            }
            return true;
        }
        return false;
    }
    private void announce(boolean alive) {
        if (ssdp == null || ssdp.isClosed()) return;
        for (String target : protocol.targets()) {
            try { send(protocol.ssdp(target, location, true, alive), InetAddress.getByName("239.255.255.250"), 1900); }
            catch (IOException e) { if (running) log.accept("SSDP announce failed: " + e.getMessage()); }
        }
    }
    private void send(String text, InetAddress destination, int port) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ssdp.send(new DatagramPacket(bytes, bytes.length, destination, port));
    }
    private void ssdpLoop() {
        byte[] bytes = new byte[8192];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(bytes, bytes.length); ssdp.receive(p);
                String message = new String(p.getData(), p.getOffset(), p.getLength(), StandardCharsets.UTF_8);
                if (!message.startsWith("M-SEARCH * HTTP/1.1\r\n") || !localPeer(p.getAddress())) continue;
                Map<String,String> h = Protocol.headers(message);
                if (!"\"ssdp:discover\"".equalsIgnoreCase(h.get("man"))) continue;
                String st = h.get("st");
                if (st == null || !(st.equals("ssdp:all") || protocol.targets().contains(st))) continue;
                int mx;
                try { mx = Math.min(5, Math.max(1, Integer.parseInt(h.get("mx")))); } catch (Exception e) { continue; }
                log.accept("DISCOVERY from " + p.getAddress().getHostAddress() + " ST=" + st);
                InetAddress peer = p.getAddress(); int port = p.getPort();
                // Scheduled replies respect MX and keep receiving while waiting.
                if (announcements.getQueue().size() < 32) {
                    announcements.schedule(() -> {
                        for (String target : protocol.targets()) if (st.equals("ssdp:all") || st.equals(target)) {
                            try { send(protocol.ssdp(target, location, false, true), peer, port); }
                            catch (IOException e) { if (running) log.accept("SSDP response failed"); }
                        }
                    }, ThreadLocalRandom.current().nextInt(mx * 900), TimeUnit.MILLISECONDS);
                }
            } catch (IOException e) { if (running) log.accept("SSDP error: " + e.getMessage()); }
        }
    }
    private void httpLoop() {
        while (running) {
            try {
                Socket socket = http.accept();
                if (!localPeer(socket.getInetAddress()) || !(socket.getLocalAddress().equals(address) || socket.getLocalAddress().isLoopbackAddress())) { socket.close(); continue; }
                socket.setSoTimeout(4000); openClients.add(socket);
                try { clients.execute(() -> handle(socket)); }
                catch (RejectedExecutionException e) { openClients.remove(socket); socket.close(); }
            } catch (IOException e) { if (running) log.accept("HTTP accept error: " + e.getMessage()); }
        }
    }
    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int b; (b = in.read()) != -1;) {
            if (b == '\n') return out.toString("UTF-8").replace("\r", "");
            if (out.size() >= 8192) throw new IOException("Header line too long");
            out.write(b);
        }
        throw new EOFException();
    }
    private void handle(Socket socket) {
        requestId.set(requests.incrementAndGet());
        try (Socket s = socket) {
            InputStream in = new BufferedInputStream(s.getInputStream());
            String[] request = line(in).split(" ");
            if (request.length != 3) return;
            Map<String,String> headers = new HashMap<>(); int total = 0;
            for (String l; !(l = line(in)).isEmpty();) {
                total += l.length(); if (total > 16384) throw new IOException("Headers too large");
                int colon = l.indexOf(':'); if (colon <= 0) throw new IOException("Bad header");
                String key = l.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                if (headers.put(key, l.substring(colon + 1).trim()) != null) throw new IOException("Duplicate header");
            }
            String path = request[1].split("\\?", 2)[0];
            String action = headers.getOrDefault("soapaction", "");
            log.accept("HTTP " + request[0] + " " + path.substring(0, Math.min(160, path.length())) + " from " + s.getInetAddress().getHostAddress());
            log.accept("HTTP_META id=" + requestId.get() + " method=" + bounded(request[0], 16) + " path=" + bounded(path, 160) + " peerPort=" + s.getPort()
                + " version=" + bounded(request[2], 16) + " host=" + bounded(headers.getOrDefault("host", ""), 100)
                + " userAgent=" + bounded(headers.getOrDefault("user-agent", ""), 180)
                + " transferEncoding=" + bounded(headers.getOrDefault("transfer-encoding", "none"), 80)
                + " contentLength=" + bounded(headers.getOrDefault("content-length", "absent"), 24));
            if (!action.isEmpty()) log.accept("SOAP " + action.substring(0, Math.min(200, action.length())));
            byte[] body;
            try { body = readBody(in, s, headers); }
            catch (FramingException e) { respond(s, e.status, "text/plain", e.getMessage()); return; }
            if (request[0].equals("GET")) {
                if (path.equals("/tmserverdevice.xml") || path.equals("/description.xml")) respond(s, 200, "text/xml", protocol.description("http://" + address.getHostAddress() + ":" + port() + "/"));
                else if (path.equals("/TmClientProfile/scpd.xml")) respond(s, 200, "text/xml", protocol.scpd(true));
                else if (path.equals("/TmApplicationServer/scpd.xml")) respond(s, 200, "text/xml", protocol.scpd(false));
                else if (staticScreen && path.equals(LabIcon.PATH)) respond(s, 200, "image/png", LabIcon.png());
                else if (path.equals("/health")) respond(s, 200, "text/plain", staticScreen ? "MirrorLink Lab: static RFB test; no phone capture or attestation\n" : "MirrorLink Lab: discovery only; no VNC or attestation\n");
                else respond(s, 404, "text/plain", "Not found");
            } else if (request[0].equals("POST") && (path.equals("/TmClientProfile/control") || path.equals("/TmApplicationServer/control"))) {
                Protocol.Reply reply = protocol.control(path.contains("TmClientProfile") ? Protocol.PROFILE : Protocol.APP, action, new String(body, StandardCharsets.UTF_8), s.getInetAddress());
                Map<String,String> controlHeaders = new LinkedHashMap<>();
                controlHeaders.put("EXT", "");
                controlHeaders.put("SERVER", serverIdentity());
                respond(s, reply.status, "text/xml; charset=utf-8", reply.body.getBytes(StandardCharsets.UTF_8), controlHeaders);
                log.accept("SOAP result " + reply.status + "; staticScreenMode=" + staticScreen);
            } else if (request[0].equals("SUBSCRIBE") || request[0].equals("UNSUBSCRIBE")) {
                if (body.length != 0) { respond(s, 400, "text/plain", "Event request body forbidden"); return; }
                EventSubscriptions.Reply reply = events.handle(request[0], path, s.getInetAddress(), headers);
                respond(s, reply.code, "text/xml", new byte[0], reply.headers);
                reply.afterResponse();
            } else respond(s, 405, "text/plain", "Method not supported");
        } catch (Exception e) { if (running) log.accept("HTTP request rejected: " + e.getClass().getSimpleName()); }
        finally { openClients.remove(socket); requestId.remove(); }
    }
    private static final class FramingException extends IOException {
        final int status;
        FramingException(int status, String message) { super(message); this.status = status; }
    }
    private static byte[] readBytes(InputStream in, int length) throws IOException {
        byte[] bytes = new byte[length];
        new DataInputStream(in).readFully(bytes); return bytes;
    }
    private byte[] readBody(InputStream in, Socket socket, Map<String,String> headers) throws IOException {
        String coding = headers.get("transfer-encoding");
        if (coding != null && headers.containsKey("content-length")) throw new FramingException(400, "Ambiguous body framing");
        if (coding != null && !coding.equalsIgnoreCase("chunked")) throw new FramingException(501, "Unsupported transfer coding");
        int length = 0;
        if (coding == null) {
            String raw = headers.getOrDefault("content-length", "0");
            if (!raw.matches("[0-9]+")) throw new FramingException(400, "Invalid content length");
            long value;
            try { value = Long.parseLong(raw); } catch (NumberFormatException e) { throw new FramingException(413, "Body size limit"); }
            if (value > 65536) throw new FramingException(413, "Body size limit");
            length = (int)value;
        }
        String expect = headers.get("expect");
        if (expect != null) {
            if (!expect.equalsIgnoreCase("100-continue")) throw new FramingException(417, "Unsupported expectation");
            socket.getOutputStream().write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
        }
        if (coding == null) return readBytes(in, length);
        ByteArrayOutputStream decoded = new ByteArrayOutputStream();
        int framingBytes = 0;
        for (int chunks = 0; chunks < 1024; chunks++) {
            String sizeLine = line(in); framingBytes += sizeLine.length();
            if (framingBytes > 16384) throw new FramingException(413, "Chunk metadata limit");
            String raw = sizeLine.split(";", 2)[0];
            if (!raw.matches("[0-9a-fA-F]+")) throw new FramingException(400, "Invalid chunk size");
            long size;
            try { size = Long.parseLong(raw, 16); } catch (NumberFormatException e) { throw new FramingException(413, "Chunk size limit"); }
            if (size > 65536 - decoded.size()) throw new FramingException(413, "Body size limit");
            if (size == 0) {
                for (String trailer; !(trailer = line(in)).isEmpty();) {
                    framingBytes += trailer.length();
                    if (framingBytes > 16384) throw new FramingException(413, "Trailer size limit");
                    int colon = trailer.indexOf(':');
                    if (colon < 1) throw new FramingException(400, "Invalid trailer");
                    String key = trailer.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                    if (Arrays.asList("content-length", "transfer-encoding", "host", "soapaction", "authorization").contains(key))
                        throw new FramingException(400, "Control field in trailer");
                }
                log.accept("HTTP_BODY id=" + requestId.get() + " framing=chunked decodedBytes=" + decoded.size());
                return decoded.toByteArray();
            }
            decoded.write(readBytes(in, (int)size));
            if (in.read() != '\r' || in.read() != '\n') throw new FramingException(400, "Invalid chunk delimiter");
        }
        throw new FramingException(413, "Chunk count limit");
    }
    private static String bounded(String value, int maximum) {
        return value.substring(0, Math.min(maximum, value.length())).replaceAll("[\\p{Cntrl}]", "?");
    }
    private static String serverIdentity() {
        // Runtime platform and our own prototype identity; no OEM/certification claim.
        String os = System.getProperty("os.name", "Java").replaceAll("[^A-Za-z0-9._-]", "_");
        String version = System.getProperty("os.version", "unknown").replaceAll("[^A-Za-z0-9._-]", "_");
        return bounded(os, 32) + "/" + bounded(version, 64) + " UPnP/1.0 MirrorLinkLab/0.2";
    }
    private void respond(Socket s, int code, String type, String body) throws IOException {
        respond(s, code, type + "; charset=utf-8", body.getBytes(StandardCharsets.UTF_8));
    }
    private void respond(Socket s, int code, String type, byte[] data) throws IOException {
        respond(s, code, type, data, Collections.emptyMap());
    }
    private void respond(Socket s, int code, String type, byte[] data, Map<String,String> extra) throws IOException {
        StringBuilder additional = new StringBuilder();
        for (Map.Entry<String,String> header : extra.entrySet()) additional.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
        String reason = code == 200 ? "OK" : "Error";
        OutputStream out = s.getOutputStream();
        out.write(("HTTP/1.1 " + code + " " + reason + "\r\nContent-Type: " + type + "\r\nContent-Length: " + data.length + "\r\nConnection: close\r\n" + additional + "\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(data); out.flush();
        String digest;
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            digest = hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
        log.accept("HTTP_RESPONSE id=" + requestId.get() + " status=" + code + " bytes=" + data.length + " sha256=" + digest);
    }
    public synchronized void close() {
        if (running) announce(false);
        running = false; announcements.shutdownNow();
        if (events != null) events.close();
        if (screen != null) screen.close();
        if (idleRtp != null) idleRtp.close();
        if (ssdp != null) ssdp.close();
        try { if (http != null) http.close(); } catch (IOException ignored) {}
        synchronized (openClients) { for (Socket s : openClients) try { s.close(); } catch (IOException ignored) {} }
        clients.shutdownNow();
    }
}
