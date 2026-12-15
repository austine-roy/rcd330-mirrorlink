package dev.mirrorlink.lab;

import java.io.StringReader;
import java.io.StringWriter;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Experimental subset, not a certified MirrorLink server. */
public final class Protocol {
    public static final String DEVICE = "urn:schemas-upnp-org:device:TmServerDevice:1";
    public static final String APP = "urn:schemas-upnp-org:service:TmApplicationServer:1";
    public static final String PROFILE = "urn:schemas-upnp-org:service:TmClientProfile:1";
    private final String uuid;
    private volatile boolean launched;
    private boolean homeListing;
    private boolean referenceMode;
    private boolean s6AudioHome;
    private java.util.function.BooleanSupplier aaAvailable=()->false,aaReady=()->false;
    public void setAndroidAutoBridge(java.util.function.BooleanSupplier available,java.util.function.BooleanSupplier ready){aaAvailable=available;aaReady=ready;}
    private java.util.function.BooleanSupplier launcherEnabled=()->false;
    private java.util.function.IntPredicate shortcutLaunch=id->false;
    public void setHeadunitLauncher(java.util.function.BooleanSupplier enabled,java.util.function.IntPredicate launch){launcherEnabled=enabled;shortcutLaunch=launch;}
    private boolean launcher(){return s6AudioHome&&launcherEnabled.getAsBoolean();}
    private boolean aa(){return !launcher()&&s6AudioHome&&aaAvailable.getAsBoolean();}
    private java.util.function.BooleanSupplier lgAvailable=()->false;
    private java.util.function.IntPredicate lgLaunch=id->false;
    public void setLgBridge(java.util.function.BooleanSupplier available,java.util.function.IntPredicate launch){lgAvailable=available;lgLaunch=launch;}
    private boolean lg(){return s6AudioHome&&lgAvailable.getAsBoolean();}
    private static final String LG_XML="<app><appID>0x12</appID><name>LG MirrorDrive (bridge)</name><description>Original installed LG app through independent screen sharing; CCC certification unverified</description><iconList><icon><mimetype>image/png</mimetype><width>128</width><height>128</height><depth>24</depth><url>/icons/static-test-v1.png</url></icon></iconList><allowedProfileIDs>0</allowedProfileIDs><remotingInfo><protocolID>VNC</protocolID></remotingInfo><appInfo><appCategory>0x00030000</appCategory></appInfo><resourceStatus>free</resourceStatus></app>";
    private boolean maps(){return s6AudioHome&&(MapsNavigation.available()||launcher());}
    private IdleRtpServer idleRtp;
    public void setIdleRtp(IdleRtpServer endpoint) { idleRtp = endpoint; }
    public void setS6AudioHome() { setReferenceMode(); s6AudioHome = true; }
    public void setReferenceMode() {
        referenceMode = true; homeListing = true; profileListing = true;
        unsignedListing = true; implicitLegacyVersion = true; unqualifiedListing = false;
    }
    private boolean profileListing;
    private boolean unqualifiedListing;
    public void setUnqualifiedListing(boolean enabled) { unqualifiedListing = enabled; }
    private boolean unsignedListing;
    private boolean implicitLegacyVersion;
    public void setImplicitLegacyVersion(boolean enabled) { implicitLegacyVersion = enabled; }
    public void setUnsignedListing(boolean enabled) { unsignedListing = enabled; }
    private volatile int launchedId = 1;
    public void setProfileListing(boolean enabled) { profileListing = enabled; }
    public void setHomeListing(boolean enabled) { homeListing = enabled; }
    public int displayedAppId() { return launchedId; }
    public boolean navigationCapture(){return launchedId==17&&isLaunched()&&MapsNavigation.available();}
    private Runnable terminateDisplay = () -> {};
    private java.util.function.BooleanSupplier displayReady = () -> false;
    public void setLifecycle(Runnable terminate, java.util.function.BooleanSupplier ready) {
        terminateDisplay = terminate; displayReady = ready;
    }
    public boolean isLaunched() { return launched&&(launchedId!=18||lg()&&PhoneFrames.snapshot()!=null)&&(launchedId!=17||maps()&&(MapsNavigation.ready()||launcher()&&PhoneFrames.snapshot()!=null))&&(launchedId!=16||aa()&&aaReady.getAsBoolean()); }
    private java.util.function.Supplier<String> display = () -> null;
    public void setDisplay(java.util.function.Supplier<String> display) { this.display = display; }
    private java.util.function.Consumer<String> diagnostics = message -> {};
    public void setDiagnostics(java.util.function.Consumer<String> diagnostics) { this.diagnostics = diagnostics; }
    private boolean profileInUse;
    private String clientProfile = "<clientProfile/>";
    public Protocol(String uuid) { this.uuid = uuid; }
    public String udn() { return "uuid:" + uuid; }
    public List<String> targets() { return Arrays.asList("upnp:rootdevice", udn(), DEVICE, APP, PROFILE); }
    public static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;");
    }
    private static String tag(String name, String value) { return "<" + name + ">" + escape(value) + "</" + name + ">"; }
    private static String service(String name) {
        return "<service><serviceType>urn:schemas-upnp-org:service:" + name + ":1</serviceType>"
            + "<serviceId>urn:upnp-org:serviceId:" + name + "</serviceId>"
            + "<SCPDURL>/" + name + "/scpd.xml</SCPDURL><controlURL>/" + name + "/control</controlURL>"
            + "<eventSubURL>/" + name + "/events</eventSubURL></service>";
    }
    private boolean galaxyS6Identity;
    public void setGalaxyS6Identity(boolean enabled) { galaxyS6Identity = enabled; }
    public String description(String base) {
        return "<?xml version=\"1.0\"?><root xmlns=\"urn:schemas-upnp-org:device-1-0\">"
            + "<specVersion><major>1</major><minor>0</minor></specVersion>" + tag("URLBase", base)
            + "<device>" + tag("deviceType", DEVICE)
            + tag("friendlyName", galaxyS6Identity ? "Samsung Galaxy S6" : "MirrorLink Lab prototype")
            + tag("manufacturer", galaxyS6Identity ? "Samsung" : "Independent prototype")
            + tag("modelName", galaxyS6Identity ? "Galaxy S6" : "Discovery Probe")
            + tag("modelNumber", galaxyS6Identity ? "SM-G920F" : "0.1") + tag("UDN", udn()) + "<serviceList>"
            + service("TmApplicationServer") + service("TmClientProfile") + "</serviceList>"
            // Experimental wire-protocol target; not a certification/compliance claim.
            + (implicitLegacyVersion ? "" : "<X_mirrorLinkVersion xmlns=\"urn:schemas-carconnectivity-org:ml-1-1\">"
            + "<majorVersion>1</majorVersion><minorVersion>1</minorVersion></X_mirrorLinkVersion>") + "</device></root>";
    }
    public String ssdp(String target, String location, boolean notify, boolean alive) {
        String usn = udn() + (target.equals(udn()) ? "" : "::" + target);
        String first = notify ? "NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nNT: " + target
            + "\r\nNTS: ssdp:" + (alive ? "alive" : "byebye") : "HTTP/1.1 200 OK\r\nST: " + target + "\r\nEXT:";
        return first + "\r\nCACHE-CONTROL: max-age=120\r\nLOCATION: " + location
            + "\r\nSERVER: MirrorLinkLab/0.2 UPnP/1.0 DiscoveryProbe/0.2\r\nUSN: " + usn + "\r\n\r\n";
    }
    public static Map<String,String> headers(String message) {
        Map<String,String> out = new HashMap<>();
        for (String line : message.split("\r?\n")) {
            int colon = line.indexOf(':');
            if (colon > 0) out.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
        }
        return out;
    }
    public static Document xml(String body) throws Exception {
        // Reject declarations before parsing; no external entities are needed by this protocol.
        String upper = body.toUpperCase(Locale.ROOT);
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY")) throw new IllegalArgumentException("DTD forbidden");
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true); f.setExpandEntityReferences(false);
        return f.newDocumentBuilder().parse(new InputSource(new StringReader(body)));
    }
    private static String value(Element action, String key) {
        NodeList nodes = action.getElementsByTagNameNS("*", key);
        return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent();
    }
    public static final class Reply {
        public final int status; public final String body;
        Reply(int status, String body) { this.status = status; this.body = body; }
    }
    private static String envelope(String body) {
        return "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
            + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>" + body + "</s:Body></s:Envelope>";
    }
    private static Reply fault(int code, String message) {
        return new Reply(500, envelope("<s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring>"
            + "<detail><UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\">"
            + tag("errorCode", "" + code) + tag("errorDescription", message) + "</UPnPError></detail></s:Fault>"));
    }
    public Reply control(String service, String soapAction, String body) { return control(service,soapAction,body,null); }
    public synchronized Reply control(String service, String soapAction, String body, java.net.InetAddress peer) {
        try {
            String token = soapAction.replace("\"", "").trim();
            int hash = token.indexOf('#');
            if (hash < 0 || !token.substring(0, hash).equals(service)) return fault(401, "Invalid Action");
            String name = token.substring(hash + 1);
            Document doc = xml(body);
            NodeList bodies = doc.getElementsByTagNameNS("http://schemas.xmlsoap.org/soap/envelope/", "Body");
            if (bodies.getLength() != 1) return fault(402, "Invalid Args");
            Element action = null;
            for (Node n = bodies.item(0).getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n instanceof Element) { if (action != null) return fault(402, "Invalid Args"); action = (Element)n; }
            }
            if (action == null || !name.equals(action.getLocalName()) || !service.equals(action.getNamespaceURI())) return fault(402, "Invalid Args");
            String args;
            if (service.equals(PROFILE) && name.equals("GetMaxNumProfiles")) args = tag("NumProfilesAllowed", "1");
            else if (service.equals(PROFILE) && (name.equals("SetClientProfile") || name.equals("GetClientProfile"))) {
                if (!"0".equals(value(action, "ProfileID"))) return fault(402, "Invalid Args");
                if (name.equals("SetClientProfile")) {
                    String supplied = value(action, "ClientProfile");
                    if (supplied == null) return fault(402, "Invalid Args");
                    diagnostics.accept(profileMetadata(supplied));
                    // Build the new record before committing: invalid updates leave it intact.
                    try { clientProfile = normalizeUnsupportedAudio(mergeProfile(clientProfile, supplied)); profileInUse = !supplied.isEmpty(); }
                    catch (Exception invalidProfile) { return fault(825, "Invalid Profile"); }
                }
                args = tag(name.equals("SetClientProfile") ? "ResultProfile" : "ClientProfile", clientProfile);
            } else if (service.equals(APP) && name.equals("GetCertifiedApplicationsList")) {
                // No lab app is certified, including when a dummy XML signature is present.
                List<Element> suppliedArgs = children(action);
                if (suppliedArgs.size() != 2) return fault(402, "Invalid Args");
                String filter = null, profile = null;
                for (Element arg : suppliedArgs) {
                    String ns = arg.getNamespaceURI();
                    if (ns != null && !ns.isEmpty() && !APP.equals(ns) || !children(arg).isEmpty()) return fault(402, "Invalid Args");
                    if ("AppCertFilter".equals(arg.getLocalName()) && filter == null) filter = arg.getTextContent();
                    else if ("ProfileID".equals(arg.getLocalName()) && profile == null) profile = arg.getTextContent();
                    else return fault(402, "Invalid Args");
                }
                if (!"0".equals(profile) || filter == null || filter.length() > 4096) return fault(402, "Invalid Args");
                diagnostics.accept("CERTIFIED_LIST_QUERY empty=" + filter.isEmpty() + " wildcard=" + filter.equals("*")
                    + " chars=" + filter.length() + " resultCount=0");
                args = tag("CertifiedAppList", "");
            } else if (service.equals(APP) && name.equals("GetApplicationList")) {
                if (!"0".equals(value(action, "ProfileID")) || value(action, "AppListingFilter") == null) return fault(402, "Invalid Args");
                diagnostics.accept(listingMetadata(value(action, "AppListingFilter")));
                args = tag("AppListing", display.get() == null || !matches(value(action, "AppListingFilter")) ? "<appList/>" :
                    listing(value(action, "AppListingFilter")));
            } else if (service.equals(APP) && name.equals("LaunchApplication") && display.get() != null) {
                if (!"0".equals(value(action, "ProfileID"))) return fault(402, "Invalid Args");
                int requestedId = parseLabId(value(action, "AppID") == null ? "" : value(action, "AppID"));
                if (s6AudioHome && requestedId >= 5 && requestedId <= 8) {
                    if (requestedId > 6 || idleRtp == null || peer == null) return fault(704, "Resource unavailable");
                    try {
                        String uri = idleRtp.launch(requestedId,peer);
                        diagnostics.accept("RTP_LAUNCHED appID="+requestedId+" playbackCaptureActive="+PlaybackPcm.active());
                        return new Reply(200,envelope("<u:LaunchApplicationResponse xmlns:u=\""+APP+"\">"+tag("AppURI",uri)+"</u:LaunchApplicationResponse>"));
                    } catch (java.io.IOException unavailable) { return fault(704,"Resource unavailable"); }
                }
                if (!isTestApp(value(action, "AppID"))) return fault(701, "Invalid AppID");
                if(isId(value(action,"AppID"),16)&&!aaReady.getAsBoolean())return fault(704,"Resource unavailable");
                String uri = display.get();
                if (uri == null) return fault(704, "Resource unavailable");
                if(isId(value(action,"AppID"),17)&&!(MapsNavigation.ready()||launcher()&&PhoneFrames.snapshot()!=null))return fault(704,"Resource unavailable");
                if(isId(value(action,"AppID"),18)&&(PhoneFrames.snapshot()==null||!lgLaunch.test(18)))return fault(704,"Resource unavailable");
                int nextId = (int)Long.parseLong(value(action, "AppID").substring(2), 16);
                if(launcher()&&(nextId==1||nextId==17)){
                    if(PhoneFrames.snapshot()==null||!shortcutLaunch.test(nextId))return fault(704,"Resource unavailable");
                    diagnostics.accept("HEADUNIT_SHORTCUT launchedAppId="+nextId+" fullDisplay=true certification=false");
                }
                if (launched && launchedId != nextId) terminateDisplay.run();
                launchedId = nextId; launched = true;
                args = tag("AppURI", uri);
            } else if (service.equals(APP) && name.equals("GetApplicationStatus")) {
                String id = value(action, "AppID");
                boolean available = display.get() != null;
                if (!"*".equals(id) && (!(isTestApp(id)||isAudioApp(id)) || !available)) return fault(810, "Bad AppId");
                args = tag("AppStatus", "<appStatusList xmlns=\"urn:schemas-upnp-org:tmapplicationserver:appstatus-1-0\">"
                    + (available ? statusEntry(1, id, available) + (homeListing && !launcher() ? statusEntry(2, id, available) : "") + (aa()?statusEntry(16,id,available):"") + (maps()?statusEntry(17,id,available):"") + (lg()?statusEntry(18,id,available):"") + audioStatus(id) : "") + "</appStatusList>");
            } else if (service.equals(APP) && name.equals("TerminateApplication")) {
                if (!"0".equals(value(action, "ProfileID"))) return fault(830, "Invalid Profile ID");
                if (isAudioApp(value(action,"AppID"))) {
                    if(idleRtp!=null)idleRtp.terminate(parseLabId(value(action,"AppID")));
                    return new Reply(200,envelope("<u:TerminateApplicationResponse xmlns:u=\""+APP+"\">"+tag("TerminationResult","true")+"</u:TerminateApplicationResponse>"));
                }
                if (!isTestApp(value(action, "AppID")) || display.get() == null) return fault(810, "Bad AppId");
                if (isId(value(action, "AppID"), 1) || isId(value(action,"AppID"),launchedId)) {
                    launched = false; terminateDisplay.run();
                }
                args = tag("TerminationResult", "true");
            } else return fault(401, "Invalid Action");
            return new Reply(200, envelope("<u:" + name + "Response xmlns:u=\"" + service + "\">" + args + "</u:" + name + "Response>"));
        } catch (Exception e) { return fault(402, "Invalid Args"); }
    }
    public synchronized Map<String,String> eventState(boolean profile) {
        Map<String,String> values = new LinkedHashMap<>();
        if(profile) values.put("UnusedProfileIDs", profileInUse ? "" : "0");
        else {
            boolean available = display.get() != null;
            values.put("AppListUpdate", available ? (s6AudioHome ? (launcher()?"0x1,0x5,0x6,0x7,0x8":"0x1,0x2,0x5,0x6,0x7,0x8") : homeListing ? "0x1,0x2" : "0x1")+(aa()?",0x10":"")+(maps()?",0x11":"")+(lg()?",0x12":"") : "");
            values.put("AppStatusUpdate", available ? (s6AudioHome ? (launcher()?"0x1,0x5,0x6,0x7,0x8":"0x1,0x2,0x5,0x6,0x7,0x8") : homeListing ? "0x1,0x2" : "0x1")+(aa()?",0x10":"")+(maps()?",0x11":"")+(lg()?",0x12":"") : "");
            values.put("_AppStatusUpdate", !available || !launched ? "Notrunning" : (displayReady.getAsBoolean() ? "Foreground" : "Background") + ":" + launchedId);
            if(s6AudioHome)values.put("_AppStatusUpdate",values.get("_AppStatusUpdate")+audioStatus("*"));
        }
        return values;
    }
    private static boolean isId(String id, int number) {
        return id != null && id.matches("0[xX][a-fA-F0-9]{1,8}") && Long.parseLong(id.substring(2), 16) == number;
    }
    private boolean isAudioApp(String id) { int n = parseLabId(id == null ? "" : id);return s6AudioHome && n >= 5 && n <= 8; }
    private String audioStatus(String requested) {
        String result="";
        if(s6AudioHome)for(int id=5;id<=8;id++)if("*".equals(requested)||isId(requested,id))
            result+="<appStatus><appID>0x"+id+"</appID><status><profileID>0</profileID><statusType>"+(idleRtp!=null&&idleRtp.active(id)?"Foreground":"Notrunning")+"</statusType></status></appStatus>";
        return result;
    }
    private boolean isTestApp(String id) { return isId(id, 1) || homeListing && !launcher() && isId(id, 2) || aa()&&isId(id,16) || maps()&&isId(id,17) || lg()&&isId(id,18); }
    private String appStatus(int id, boolean available) {
        return !available || !launched || (id != 1 || launcher()) && launchedId != id ? "Notrunning" : displayReady.getAsBoolean() ? "Foreground" : "Background";
    }
    private String statusEntry(int id, String requested, boolean available) {
        if (!"*".equals(requested) && !isId(requested,id)) return "";
        return "<appStatus><appID>0x" + Integer.toHexString(id) + "</appID><status><profileID>0</profileID><statusType>" + appStatus(id,available) + "</statusType></status></appStatus>";
    }
    private String s6Listing(String filter) {
        try {
            Document doc = xml(S6AudioHomeList.XML);
            Element root = doc.getDocumentElement();
            if(aa())root.appendChild(doc.importNode(xml(AndroidAutoEntry.XML).getDocumentElement(),true));
            if(maps())root.appendChild(doc.importNode(xml(launcher()?MapsNavigation.SHORTCUT_XML:MapsNavigation.XML).getDocumentElement(),true));
            if(lg())root.appendChild(doc.importNode(xml(LG_XML).getDocumentElement(),true));
            for (Element app : children(root)) {
                int appId = parseLabId(value(app,"appID"));
                if(launcher()&&appId==2){root.removeChild(app);continue;}
                if(launcher()&&appId==1){
                    app.getElementsByTagName("name").item(0).setTextContent("Phone screen");
                    app.getElementsByTagName("description").item(0).setTextContent("Shared phone display; opens phone Home; not drive certified");
                }
                if(appId>=5&&appId<=6&&idleRtp!=null&&idleRtp.active(appId)) {
                    Element status=(Element)app.getElementsByTagName("resourceStatus").item(0);if(status!=null)status.setTextContent("busy");
                }
                boolean match = true;
                for (String[] pair : filterTerms(filter)) {
                    String actual = pair[0].equals("protocolid") ? value((Element)app.getElementsByTagName("remotingInfo").item(0), "protocolID")
                        : pair[0].equals("appcategory") ? value((Element)app.getElementsByTagName("appInfo").item(0), "appCategory")
                        : pair[0].equals("appid") ? value(app,"appID") : null;
                    if (actual != null && !pair[1].equals("*") && !(pair[0].equals("appid") ? isId(actual, parseLabId(pair[1])) : actual.equalsIgnoreCase(pair[1]))) match = false;
                }
                if (!match) root.removeChild(app);
            }
            Transformer t = TransformerFactory.newInstance().newTransformer();
            t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION,"yes");
            StringWriter out = new StringWriter();t.transform(new DOMSource(root),new StreamResult(out));return out.toString();
        } catch (Exception e) { throw new IllegalStateException("Invalid static S6 fixture",e); }
    }
    private static int parseLabId(String id) {
        try { return id.matches("0[xX][a-fA-F0-9]{1,8}") ? (int)Long.parseLong(id.substring(2),16) : -1; }
        catch (Exception invalid) { return -1; }
    }
    private String listing(String filter) {
        if (s6AudioHome) return s6Listing(filter);
        boolean server = matchesEntry(filter,1), home = homeListing && matchesEntry(filter,2);
        String xml = server ? (home ? HomeAppList.BOTH : DummyAppList.XML) : home ? HomeAppList.HOME : "<appList/>";
        if (profileListing) xml = server ? (home ? ProfileAppList.BOTH : ProfileAppList.SERVER) : home ? ProfileAppList.HOME : "<appList/>";
        if (unqualifiedListing) {
            if (!profileListing || homeListing || unsignedListing || implicitLegacyVersion) throw new IllegalStateException("Unqualified experiment requires isolated signed profile0 listing");
            xml = server ? UnqualifiedAppList.XML : "<appList/>";
        }
        if (referenceMode) xml = server ? (home ? ReferenceAppList.BOTH : ReferenceAppList.SERVER) : home ? ReferenceAppList.HOME : "<appList/>";
        if (unsignedListing) {
            int start = xml.indexOf("<ds:Signature ");
            int end = xml.indexOf("</ds:Signature>", start);
            if (start >= 0 && end >= start) xml = xml.substring(0,start) + xml.substring(end + "</ds:Signature>".length());
        }
        return xml;
    }
    private static String number(Element parent, String name) {
        String text = value(parent, name);
        return text == null ? "absent" : text.matches("[0-9]{1,3}") ? text : "invalid";
    }
    static String profileMetadata(String supplied) {
        if (supplied.isEmpty()) return "CLIENT_PROFILE_META reset=true";
        try {
            Element root = xml(supplied).getDocumentElement();
            Element version = null, audio = null;
            boolean certificates = false;
            for (Element child : children(root)) {
                if (!profileNamespace(child.getNamespaceURI())) continue;
                if (child.getLocalName().equals("mirrorLinkVersion")) version = child;
                if (child.getLocalName().equals("rtpStreaming") && sameNamespace(root, child)) audio = child;
                if (child.getLocalName().equals("certificates")) certificates = true;
            }
            return "CLIENT_PROFILE_META reset=false reportedMajor=" + (version == null ? "absent" : number(version, "majorVersion"))
                + " reportedMinor=" + (version == null ? "absent" : number(version, "minorVersion"))
                + " audioIPL=" + audioSettingClass(audio, "audioIPL", "4800")
                + " audioMPL=" + audioSettingClass(audio, "audioMPL", "9600")
                + " certificatesPresent=" + certificates
                + " signaturePresent=" + (root.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature").getLength() > 0);
        } catch (Exception malformed) { return "CLIENT_PROFILE_META malformed=true"; }
    }
    private static String audioSettingClass(Element audio, String field, String fallback) {
        if (audio == null) return "absent";
        Element found = null;
        for (Element child : children(audio)) {
            if (!field.equals(child.getLocalName()) || !sameNamespace(audio, child)) continue;
            if (found != null) return "duplicate";
            found = child;
        }
        if (found == null) return "absent";
        String text = found.getTextContent();
        if (!children(found).isEmpty() || !text.matches("[0-9]{1,10}")) return "invalid";
        try {
            long n = Long.parseLong(text);
            if (n > Integer.MAX_VALUE) return "invalid";
            return n == Long.parseLong(fallback) ? "default" : "nondefault";
        } catch (NumberFormatException invalid) { return "invalid"; }
    }
    private static String filterKey(String key) {
        String k = key.trim().toLowerCase(Locale.ROOT);
        if (k.equals("remotinginfo@protocolid")) return "protocolid";
        if (k.equals("appinfo@appcategory")) return "appcategory";
        return k;
    }
    private static List<String[]> filterTerms(String filter) {
        List<String[]> result = new ArrayList<>();
        // Commas inside quoted values do not separate filter clauses.
        StringBuilder term = new StringBuilder(); boolean quoted = false;
        for (int i = 0; i <= filter.length(); i++) {
            char c = i == filter.length() ? ',' : filter.charAt(i);
            if (c == '"') quoted = !quoted;
            if (c == ',' && !quoted) {
                String[] pair = term.toString().trim().split("=", 2); term.setLength(0);
                if (pair.length != 2) continue;
                String expected = pair[1].trim();
                if (expected.length() >= 2 && expected.startsWith("\"") && expected.endsWith("\""))
                    expected = expected.substring(1, expected.length() - 1);
                result.add(new String[]{filterKey(pair[0]), expected});
            } else term.append(c);
        }
        return result;
    }
    static String listingMetadata(String filter) {
        String protocol = "unspecified";
        int known = 0, ignored = 0;
        for (String[] pair : filterTerms(filter)) {
            if (Arrays.asList("protocolid", "appcategory", "appid").contains(pair[0])) known++; else ignored++;
            if (!pair[0].equals("protocolid")) continue;
            String token = pair[1].toUpperCase(Locale.ROOT);
            protocol = Arrays.asList("VNC", "DAP", "RTP", "CDB", "BTA2DP", "BTHFP", "WFD", "NONE", "*").contains(token) ? token : "other";
        }
        // No raw names/values: classify and fingerprint instead of recording identities.
        String hash;
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(filter.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte v : digest) hex.append(String.format(Locale.ROOT, "%02x", v & 255));
            hash = hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        return "APP_LIST_QUERY protocol=" + protocol + " wildcard=" + filter.trim().equals("*")
            + " empty=" + filter.trim().isEmpty() + " knownTerms=" + known + " ignoredTerms=" + ignored
            + " chars=" + filter.length() + " sha256=" + hash;
    }
    private static final String PROFILE_NS = "urn:schemas-upnp-org:tmclientprofile:clientprofile-1-0";
    private static boolean profileNamespace(String ns) { return ns == null || ns.isEmpty() || PROFILE_NS.equals(ns); }
    private static boolean sameName(Element a, Element b) {
        return Objects.equals(a.getNamespaceURI(), b.getNamespaceURI()) && a.getLocalName().equals(b.getLocalName());
    }
    private static List<Element> children(Element e) {
        List<Element> out = new ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element) out.add((Element)n);
        return out;
    }
    private static String mergeProfile(String stored, String supplied) throws Exception {
        if (supplied.isEmpty()) return "<clientProfile/>"; // Explicit reset; not a partial update.
        if (supplied.length() > 65536) throw new IllegalArgumentException("Profile too large");
        Document update = xml(supplied);
        Element root = update.getDocumentElement();
        if (!"clientProfile".equals(root.getLocalName()) || !profileNamespace(root.getNamespaceURI()))
            throw new IllegalArgumentException("Wrong profile root");
        Document record = xml(stored);
        Element current = record.getDocumentElement();
        if (children(current).isEmpty()) return supplied; // Keep first registration byte-for-byte.
        if (!sameName(current, root)) throw new IllegalArgumentException("Profile namespace changed");
        mergeSettings(current, root, 0);
        StringWriter out = new StringWriter();
        Transformer transformer = TransformerFactory.newInstance().newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        transformer.transform(new DOMSource(record), new StreamResult(out));
        if (out.getBuffer().length() > 65536) throw new IllegalArgumentException("Profile too large");
        return out.toString();
    }
    // This generated-screen prototype has no negotiated RTP latency implementation.
    // Part10 4.5.3.2: unsupported audioIPL/audioMPL settings use their defined defaults.
    // Do not add an RTP capability/group or alter unrelated client preferences.
    private static String normalizeUnsupportedAudio(String profile) throws Exception {
        Document doc = xml(profile);
        Element root = doc.getDocumentElement();
        boolean changed = false;
        for (Element group : children(root)) {
            if (!"rtpStreaming".equals(group.getLocalName()) || !sameNamespace(root, group)) continue;
            for (Element setting : children(group)) {
                if (!sameNamespace(group, setting)) continue;
                String fallback = "audioIPL".equals(setting.getLocalName()) ? "4800" :
                    "audioMPL".equals(setting.getLocalName()) ? "9600" : null;
                if (fallback != null && !fallback.equals(setting.getTextContent())) {
                    setting.setTextContent(fallback); changed = true;
                }
            }
        }
        if (!changed) return profile;
        StringWriter out = new StringWriter();
        Transformer transformer = TransformerFactory.newInstance().newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        transformer.transform(new DOMSource(doc), new StreamResult(out));
        if (out.getBuffer().length() > 65536) throw new IllegalArgumentException("Profile too large");
        return out.toString();
    }
    private static boolean sameNamespace(Element a, Element b) {
        return java.util.Objects.equals(a.getNamespaceURI(), b.getNamespaceURI());
    }
    private static Node insertionPoint(Element parent, Element incoming) {
        String order;
        switch (parent.getLocalName()) {
            case "clientProfile": order = "clientID friendlyName manufacturer modelName modelNumber iconPreference connectivity rtpStreaming contentRules services mirrorLinkVersion presentations misc certificates Signature"; break;
            case "iconPreference": order = "mimetype width height depth"; break;
            case "bluetooth": order = "bdAddr startConnection"; break;
            case "wifi": order = "macAddr ssid roles protectionList"; break;
            case "connectivity": order = "bluetooth wifi"; break;
            case "rtpStreaming": order = "payloadType audioIPL audioMPL lssMax lssAvg"; break;
            case "notification": order = "notiUiSupport maxActions actionNameMaxLength notiTitleMaxLength notiBodyMaxLength"; break;
            case "mirrorLinkVersion": order = "majorVersion minorVersion"; break;
            default: return null;
        }
        List<String> names = Arrays.asList(order.split(" "));
        int rank = names.indexOf(incoming.getLocalName());
        if (rank < 0 || !profileNamespace(incoming.getNamespaceURI())) return null;
        for (Element e : children(parent)) {
            int other = names.indexOf(e.getLocalName());
            if (other < 0 || other > rank) return e;
        }
        return null;
    }
    private static void mergeSettings(Element current, Element update, int depth) {
        if (depth > 24) throw new IllegalArgumentException("Profile too deep");
        // Recurse only into known singleton parameter groups. Lists and unknown
        // extensions are whole values, so removed list entries cannot linger.
        Set<String> groups = new HashSet<>(Arrays.asList("iconPreference", "connectivity", "bluetooth", "wifi",
            "rtpStreaming", "services", "notification", "mirrorLinkVersion", "misc"));
        List<Element> pending = children(update);
        Set<String> handled = new HashSet<>();
        for (Element incoming : pending) {
            String key = incoming.getNamespaceURI() + "|" + incoming.getLocalName();
            if (!handled.add(key)) continue;
            List<Element> old = new ArrayList<>(), replacements = new ArrayList<>();
            for (Element e : children(current)) if (sameName(e, incoming)) old.add(e);
            for (Element e : pending) if (sameName(e, incoming)) replacements.add(e);
            if (old.size() == 1 && replacements.size() == 1 && profileNamespace(incoming.getNamespaceURI())
                    && groups.contains(incoming.getLocalName())) {
                mergeSettings(old.get(0), incoming, depth + 1);
            } else {
                Node anchor = old.isEmpty() ? insertionPoint(current, incoming) : old.get(0);
                for (Element e : replacements) current.insertBefore(current.getOwnerDocument().importNode(e, true), anchor);
                for (Element e : old) current.removeChild(e);
            }
        }
    }
    private boolean matches(String filter) { if (s6AudioHome) return true; return matchesEntry(filter,1) || homeListing && matchesEntry(filter,2); }
    private static boolean matchesEntry(String filter, int id) {
        for (String[] pair : filterTerms(filter)) {
            String actual = pair[0].equals("protocolid") ? "VNC" : pair[0].equals("appcategory") ? (id == 1 ? "0xF0000001" : "0x00010001") : pair[0].equals("appid") ? "0x" + id : null;
            if (actual != null && !pair[1].equals("*") && !actual.equalsIgnoreCase(pair[1])) return false;
        }
        return true;
    }
    private static String argument(String name, String dir, String state) {
        return "<argument>" + tag("name", name) + tag("direction", dir) + tag("relatedStateVariable", state) + "</argument>";
    }
    private static String action(String name, String args) { return "<action>" + tag("name", name) + "<argumentList>" + args + "</argumentList></action>"; }
    private static String eventedState(String name) {
        return "<stateVariable sendEvents=\"yes\">" + tag("name", name) + "<dataType>string</dataType></stateVariable>";
    }
    private static String state(String name, String type) { return "<stateVariable sendEvents=\"no\">" + tag("name", name) + tag("dataType", type) + "</stateVariable>"; }
    public String scpd(boolean profile) {
        String actions, states;
        if (profile) {
            actions = action("GetMaxNumProfiles", argument("NumProfilesAllowed", "out", "MaxNumProfiles"))
                + action("SetClientProfile", argument("ProfileID", "in", "A_ARG_TYPE_ProfileID") + argument("ClientProfile", "in", "A_ARG_TYPE_ClientProfile") + argument("ResultProfile", "out", "A_ARG_TYPE_ClientProfile"))
                + action("GetClientProfile", argument("ProfileID", "in", "A_ARG_TYPE_ProfileID") + argument("ClientProfile", "out", "A_ARG_TYPE_ClientProfile"));
            states = eventedState("UnusedProfileIDs") + state("MaxNumProfiles", "ui2") + state("A_ARG_TYPE_ProfileID", "ui4") + state("A_ARG_TYPE_ClientProfile", "string");
        } else {
            actions = action("GetApplicationList", argument("AppListingFilter", "in", "A_ARG_TYPE_String") + argument("ProfileID", "in", "A_ARG_TYPE_ProfileID") + argument("AppListing", "out", "A_ARG_TYPE_AppList"));
            actions += action("GetCertifiedApplicationsList", argument("AppCertFilter", "in", "A_ARG_TYPE_String")
                + argument("ProfileID", "in", "A_ARG_TYPE_ProfileID") + argument("CertifiedAppList", "out", "A_ARG_TYPE_String"));
            if (display.get() != null) actions += action("LaunchApplication", argument("AppID", "in", "A_ARG_TYPE_AppID")
                + argument("ProfileID", "in", "A_ARG_TYPE_ProfileID") + argument("AppURI", "out", "A_ARG_TYPE_URI"))
                + action("GetApplicationStatus", argument("AppID", "in", "A_ARG_TYPE_AppID") + argument("AppStatus", "out", "A_ARG_TYPE_AppStatus"))
                + action("TerminateApplication", argument("AppID", "in", "A_ARG_TYPE_AppID") + argument("ProfileID", "in", "A_ARG_TYPE_ProfileID")
                    + argument("TerminationResult", "out", "A_ARG_TYPE_Bool"));
            states = eventedState("AppListUpdate") + eventedState("AppStatusUpdate") + state("A_ARG_TYPE_AppID", "string") + state("A_ARG_TYPE_URI", "uri") + state("A_ARG_TYPE_String", "string") + state("A_ARG_TYPE_ProfileID", "ui4") + state("A_ARG_TYPE_AppList", "string") + state("A_ARG_TYPE_AppStatus", "string") + state("A_ARG_TYPE_Bool", "string");
        }
        return "<?xml version=\"1.0\"?><scpd xmlns=\"urn:schemas-upnp-org:service-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><actionList>" + actions + "</actionList><serviceStateTable>" + states + "</serviceStateTable></scpd>";
    }
}
