package dev.mirrorlink.lab;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ProtocolTest {
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static String soap(String service, String action, String args) {
        return "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body><u:" + action
            + " xmlns:u=\"" + service + "\">" + args + "</u:" + action + "></s:Body></s:Envelope>";
    }
    private static String exchange(int port, String request) throws Exception {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setSoTimeout(5000); s.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[4096];
            for (int n; (n = s.getInputStream().read(b)) != -1;) out.write(b, 0, n);
            return out.toString("UTF-8");
        }
    }
    private static String setProfile(Protocol p, String profile) throws Exception {
        Protocol.Reply reply = p.control(Protocol.PROFILE, Protocol.PROFILE + "#SetClientProfile",
            soap(Protocol.PROFILE, "SetClientProfile", "<ProfileID>0</ProfileID><ClientProfile>" + Protocol.escape(profile) + "</ClientProfile>"));
        check(reply.status == 200, "profile update accepted");
        return Protocol.xml(reply.body).getElementsByTagName("ResultProfile").item(0).getTextContent();
    }
    private static void profileUpdates() throws Exception {
        Protocol p = new Protocol("profile-test");
        String ns = "urn:schemas-upnp-org:tmclientprofile:clientprofile-1-0";
        setProfile(p, "<clientProfile xmlns='" + ns + "'><clientID>car</clientID><iconPreference><width>800</width><height>480</height></iconPreference><misc><mlUiMode><mode>classic</mode><mode>immersive</mode></mlUiMode></misc></clientProfile>");
        String merged = setProfile(p, "<p:clientProfile xmlns:p='" + ns + "'><p:iconPreference><p:width>640</p:width></p:iconPreference><p:misc><p:mlUiMode><p:mode>classic</p:mode></p:mlUiMode></p:misc></p:clientProfile>");
        org.w3c.dom.Document d = Protocol.xml(merged);
        check(d.getElementsByTagNameNS(ns, "clientID").item(0).getTextContent().equals("car"), "omitted identity retained");
        check(d.getElementsByTagNameNS(ns, "width").item(0).getTextContent().equals("640"), "nested setting updated across prefixes");
        check(d.getElementsByTagNameNS(ns, "height").item(0).getTextContent().equals("480"), "omitted nested setting retained");
        check(d.getElementsByTagNameNS(ns, "mode").getLength() == 1, "list replaced without stale entries");
        check(setProfile(p, "<clientProfile xmlns='" + ns + "'/>").equals(merged), "empty element preserves record");
        String bad = soap(Protocol.PROFILE, "SetClientProfile", "<ProfileID>0</ProfileID><ClientProfile>" + Protocol.escape("<wrong/>") + "</ClientProfile>");
        Protocol.Reply rejected = p.control(Protocol.PROFILE, Protocol.PROFILE + "#SetClientProfile", bad);
        check(rejected.status == 500 && rejected.body.contains("825"), "wrong profile root rejected");
        Protocol.Reply get = p.control(Protocol.PROFILE, Protocol.PROFILE + "#GetClientProfile", soap(Protocol.PROFILE, "GetClientProfile", "<ProfileID>0</ProfileID>"));
        check(Protocol.xml(get.body).getElementsByTagName("ClientProfile").item(0).getTextContent().equals(merged), "failed update atomic and Get returns merged record");
        check(setProfile(p, "").equals("<clientProfile/>"), "empty string resets profile");
        setProfile(p, "<clientProfile><modelNumber>1</modelNumber></clientProfile>");
        String ordered = setProfile(p, "<clientProfile><friendlyName>Car &amp; Audio</friendlyName></clientProfile>");
        check(ordered.indexOf("friendlyName") < ordered.indexOf("modelNumber"), "new known fields retain schema order");
        check(Protocol.xml(ordered).getElementsByTagName("friendlyName").item(0).getTextContent().equals("Car & Audio"), "escaping survives merge");
    }
    private static final class DocumentCheck {
        static void checkServiceIds(String xml) throws Exception {
            org.w3c.dom.Document doc = Protocol.xml(xml);
            org.w3c.dom.NodeList services = doc.getElementsByTagNameNS("urn:schemas-upnp-org:device-1-0", "service");
            check(services.getLength() == 2, "only implemented services advertised");
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < services.getLength(); i++) {
                org.w3c.dom.Element service = (org.w3c.dom.Element)services.item(i);
                ids.add(service.getElementsByTagNameNS("urn:schemas-upnp-org:device-1-0", "serviceId").item(0).getTextContent());
            }
            check(ids.equals(new HashSet<>(Arrays.asList("urn:upnp-org:serviceId:TmApplicationServer", "urn:upnp-org:serviceId:TmClientProfile"))), "MirrorLink template service IDs omit version suffix");
        }
    }
    public static void main(String[] args) throws Exception {
        Protocol identity = new Protocol("identity-fixture");
        String originalIdentity = identity.description("http://127.0.0.1/");
        identity.setGalaxyS6Identity(true);
        String samsungIdentity = identity.description("http://127.0.0.1/");
        check(samsungIdentity.contains("<manufacturer>Samsung</manufacturer>") && samsungIdentity.contains("<modelNumber>SM-G920F</modelNumber>"), "Galaxy S6 identity fields");
        check(samsungIdentity.contains("<friendlyName>Samsung Galaxy S6</friendlyName>"), "Galaxy S6 friendly name");
        check(identity.udn().equals("uuid:identity-fixture"), "identity keeps local UUID");
        Protocol.xml(samsungIdentity);
        identity.setGalaxyS6Identity(false);
        check(originalIdentity.equals(identity.description("http://127.0.0.1/")), "identity toggle restores descriptor exactly");

        String armToken = "12345678-1234-1234-1234-123456789abc";
        check(ArmRequestPolicy.accept(false, 10000, 9000, armToken, ""), "fresh explicit arm request accepted");
        check(!ArmRequestPolicy.accept(true, 10000, 9000, armToken, ""), "activity restoration cannot arm");
        check(!ArmRequestPolicy.accept(false, 50000, 9000, armToken, ""), "stale intent cannot arm");
        check(!ArmRequestPolicy.accept(false, 10000, 9000, armToken, armToken), "consumed token cannot re-arm");
        check(!ArmRequestPolicy.accept(false, 10000, 9000, null, ""), "legacy bare extra cannot arm");
        check(CarNetworkPolicy.accepts("192.168.7.2", 24), "MirrorLink USB network accepted");
        check(!CarNetworkPolicy.accepts("10.55.222.166", 24), "eighth-attempt internet subnet rejected");
        check(!CarNetworkPolicy.accepts("192.168.7.2", 16), "wrong prefix rejected");
        profileUpdates();
        List<String> metadata = new ArrayList<>();
        Protocol observed = new Protocol("metadata"); observed.setDiagnostics(metadata::add);
        setProfile(observed, "<clientProfile><clientID>private-id</clientID><friendlyName>private-name</friendlyName><mirrorLinkVersion><majorVersion>1</majorVersion><minorVersion>1</minorVersion></mirrorLinkVersion><certificates><clientDevice>private-certificate</clientDevice></certificates></clientProfile>");
        check(metadata.get(0).contains("reportedMajor=1 reportedMinor=1 audioIPL=absent audioMPL=absent certificatesPresent=true signaturePresent=false"), "bounded reported profile version metadata");
        check(metadata.stream().noneMatch(m -> m.contains("private-")), "no profile identity or certificate contents logged");
        check(Protocol.profileMetadata("<clientProfile/>").contains("reportedMajor=absent reportedMinor=absent"), "missing version not guessed");
        check(Protocol.profileMetadata("<clientProfile><mirrorLinkVersion><majorVersion>secret</majorVersion></mirrorLinkVersion></clientProfile>").contains("reportedMajor=invalid"), "arbitrary version values excluded");
        check(Protocol.listingMetadata("remotingInfo@protocolID=\"DAP\",appCategory=\"0xF0000001\"").contains("protocol=DAP"), "DAP search identified");
        check(Protocol.listingMetadata("protocolId=\"private-protocol\"").contains("protocol=other"), "arbitrary filter values excluded");
        check(Protocol.listingMetadata("name=\"private, name\",remotingInfo@protocolID=\"DAP\"").contains("protocol=DAP"), "quoted comma preserves later known clause");
        check(Protocol.listingMetadata("").contains("empty=true knownTerms=0 ignoredTerms=0"), "empty filter distinguished");
        Protocol p = new Protocol("c0a995cb-92bf-4bf3-b29e-69e749dd70ab");
        Protocol.xml(p.description("http://127.0.0.1:49152/")); Protocol.xml(p.scpd(true)); Protocol.xml(p.scpd(false));
        DocumentCheck.checkServiceIds(p.description("http://127.0.0.1:49152/"));
        org.w3c.dom.Document description = Protocol.xml(p.description("http://127.0.0.1:49152/"));
        org.w3c.dom.Element version = (org.w3c.dom.Element)description.getElementsByTagNameNS("urn:schemas-carconnectivity-org:ml-1-1", "X_mirrorLinkVersion").item(0);
        check(version != null && version.getElementsByTagNameNS("urn:schemas-carconnectivity-org:ml-1-1", "minorVersion").item(0).getTextContent().equals("1"), "explicit experimental1.1 descriptor namespace");
        check(!p.ssdp(Protocol.DEVICE, "http://127.0.0.1/test.xml", false, true).contains("Android/13"), "no stale OS version claim");
        String profile = "<clientProfile><friendlyName>Car &amp; Audio</friendlyName></clientProfile>";
        String body = soap(Protocol.PROFILE, "SetClientProfile", "<ProfileID>0</ProfileID><ClientProfile>" + Protocol.escape(profile) + "</ClientProfile>");
        Protocol.Reply r = p.control(Protocol.PROFILE, "\"" + Protocol.PROFILE + "#SetClientProfile\"", body);
        check(r.status == 200, "SetClientProfile");
        check(Protocol.xml(r.body).getElementsByTagName("ResultProfile").item(0).getTextContent().equals(profile), "escaped profile roundtrip");
        check(p.control(Protocol.APP, Protocol.PROFILE + "#SetClientProfile", body).status == 500, "reject wrong service");
        check(p.control(Protocol.PROFILE, Protocol.PROFILE + "#SetClientProfile", body.replace("<ProfileID>0", "<ProfileID>1")).status == 500, "reject unsupported profile ID");
        check(p.control(Protocol.APP, Protocol.APP + "#LaunchApplication", soap(Protocol.APP, "LaunchApplication", "")).body.contains("401"), "unsupported launch explicit fault");
        String apps = soap(Protocol.APP, "GetApplicationList", "<AppListingFilter>*</AppListingFilter><ProfileID>0</ProfileID>");
        r = p.control(Protocol.APP, Protocol.APP + "#GetApplicationList", apps);
        check(r.status == 200 && Protocol.xml(r.body).getElementsByTagName("AppListing").item(0).getTextContent().equals("<appList/>"), "no fake VNC app");
        boolean rejected = false;
        try { Protocol.xml("<!DOCTYPE a [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><a>&x;</a>"); } catch (Exception e) { rejected = true; }
        check(rejected, "DTD rejected");
        check(Protocol.headers("M-SEARCH * HTTP/1.1\r\nsT: " + Protocol.DEVICE + "\r\n").get("st").equals(Protocol.DEVICE), "case-insensitive headers");
        String ssdp = p.ssdp(Protocol.DEVICE, "http://127.0.0.1/test.xml", false, true);
        check(ssdp.startsWith("HTTP/1.1 200 OK\r\n") && ssdp.endsWith("\r\n\r\n"), "SSDP framing");
        InetAddress loop = InetAddress.getByName("127.0.0.1"); NetworkInterface ni = NetworkInterface.getByInetAddress(loop);
        List<String> logs = Collections.synchronizedList(new ArrayList<>());
        try (DiscoveryServer server = new DiscoveryServer("c0a995cb-92bf-4bf3-b29e-69e749dd70ab", ni, loop, 0, logs::add)) {
            server.start();
            String response = exchange(server.port(), "GET /tmserverdevice.xml HTTP/1.1\r\nHost: localhost\r\nUser-Agent: LabReceiver/1\r\nAuthorization: Bearer do-not-log-this\r\n\r\n");
            check(response.contains("200 OK") && response.contains(Protocol.DEVICE), "HTTP description");
            Protocol.xml(response.split("\r\n\r\n", 2)[1]);
            response = exchange(server.port(), "POST /TmApplicationServer/control HTTP/1.1\r\nHost: localhost\r\nSOAPAction: \"" + Protocol.APP + "#GetApplicationList\"\r\nContent-Length: " + apps.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + apps);
            check(response.contains("200 OK") && response.contains("&lt;appList/&gt;"), "HTTP SOAP");
            String chunkHeaders = "POST /TmApplicationServer/control HTTP/1.1\r\nHost: localhost\r\nTransfer-Encoding: chunked\r\nSOAPAction: \"" + Protocol.APP + "#GetApplicationList\"\r\n\r\n";
            String chunks = Integer.toHexString(17) + ";test=1\r\n" + apps.substring(0, 17) + "\r\n" + Integer.toHexString(apps.length() - 17) + "\r\n" + apps.substring(17) + "\r\n0\r\nX-Test: ignored\r\n\r\n";
            check(exchange(server.port(), chunkHeaders.replace("\r\n\r\n", "\r\nExpect: 100-continue\r\n\r\n") + chunks).contains("100 Continue\r\n\r\nHTTP/1.1 200 OK"), "100-continue interim response before chunked SOAP result");
            check(exchange(server.port(), chunkHeaders + chunks).contains("&lt;appList/&gt;"), "chunked SOAP with extension and trailer decoded");
            check(exchange(server.port(), chunkHeaders.replace("\r\n\r\n", "\r\nContent-Length: 0\r\n\r\n") + chunks).contains("400"), "reject ambiguous TE and length");
            check(exchange(server.port(), chunkHeaders + "10001\r\n").contains("413"), "chunked body limit before allocation");
            check(exchange(server.port(), chunkHeaders + "xyz\r\n").contains("400"), "malformed chunk rejected");
            check(exchange(server.port(), chunkHeaders + "1\r\nx!!").contains("400"), "bad chunk delimiter rejected");
            check(exchange(server.port(), chunkHeaders + "0\r\nContent-Length: 1\r\n\r\n").contains("400"), "framing trailer rejected");
            check(exchange(server.port(), "GET /tmserverdevice.xml HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n").contains("200 OK"), "empty chunked GET accepted");
            check(exchange(server.port(), "GET /missing HTTP/1.1\r\nHost: localhost\r\n\r\n").contains("404"), "unknown path");
            check(exchange(server.port(), "SUBSCRIBE /TmApplicationServer/events HTTP/1.1\r\nHost: localhost\r\n\r\n").contains("412"), "invalid subscription precondition rejected");
            check(exchange(server.port(), "POST / HTTP/1.1\r\nContent-Length: 999999\r\n\r\n").contains("413"), "body size bounded");
            try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(loop, 0))) {
                socket.setSoTimeout(5000);
                byte[] search = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: " + Protocol.DEVICE + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
                socket.send(new DatagramPacket(search, search.length, loop, 1900));
                DatagramPacket reply = new DatagramPacket(new byte[8192], 8192); socket.receive(reply);
                String text = new String(reply.getData(), 0, reply.getLength(), StandardCharsets.UTF_8);
                check(text.startsWith("HTTP/1.1 200 OK") && text.contains("ST: " + Protocol.DEVICE), "SSDP socket response");
            }
        }
        check(logs.stream().anyMatch(s -> s.contains(" DISCOVERY")), "discovery diagnostic");
        check(logs.stream().anyMatch(s -> s.matches("PROBE=[a-f0-9]{8} HTTP_META id=1 .*userAgent=LabReceiver/1 transferEncoding=none contentLength=absent")), "correlated bounded receiver metadata");
        check(logs.stream().anyMatch(s -> s.matches("PROBE=[a-f0-9]{8} HTTP_RESPONSE id=1 status=200 bytes=[0-9]+ sha256=[a-f0-9]{64}")), "response completion and descriptor fingerprint");
        check(logs.stream().noneMatch(s -> s.contains("do-not-log-this")), "authorization header not recorded");
        System.out.println("PASS: protocol validation, XML handling, bounded HTTP/SOAP, SSDP socket exchange and shutdown");
    }
}
