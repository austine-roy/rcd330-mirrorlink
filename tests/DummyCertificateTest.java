package dev.mirrorlink.lab;

import java.io.*;
import java.security.cert.*;
import java.util.*;
import javax.xml.crypto.dsig.*;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import org.w3c.dom.*;

/** Independent JDK XMLDSig verifier; trusting this key locally is TEST ONLY. */
public final class DummyCertificateTest {
    private static final String DS = "http://www.w3.org/2000/09/xmldsig#";
    private static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    static boolean verify(String xml) throws Exception {
        Document doc = Protocol.xml(xml);
        Element sig = (Element)doc.getElementsByTagNameNS(DS, "Signature").item(0);
        byte[] der = Base64.getDecoder().decode(sig.getElementsByTagNameNS(DS, "X509Certificate").item(0).getTextContent());
        X509Certificate cert = (X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
        cert.checkValidity(); cert.verify(cert.getPublicKey());
        check(cert.getSubjectX500Principal().equals(cert.getIssuerX500Principal()), "dummy is self-signed");
        check(cert.getSubjectX500Principal().getName().contains("NOT CCC certified"), "honest dummy identity");
        DOMValidateContext context = new DOMValidateContext(cert.getPublicKey(), sig);
        // Historical MirrorLink mandates SHA1. Allow it only in this isolated test verifier.
        context.setProperty("org.jcp.xml.dsig.secureValidation", false);
        XMLSignature signature = XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(context);
        return signature.validate(context);
    }
    public static void main(String[] args) throws Exception {
        String listing;
        if (args.length > 0) listing = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0])), "UTF-8");
        else {
            Protocol p = new Protocol("dummy-test"); p.setDisplay(() -> "VNC://127.0.0.1:5900");
            String body = "<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><u:GetApplicationList xmlns:u='" + Protocol.APP + "'><ProfileID>0</ProfileID><AppListingFilter>*</AppListingFilter></u:GetApplicationList></s:Body></s:Envelope>";
            Protocol.Reply reply = p.control(Protocol.APP, Protocol.APP + "#GetApplicationList", body);
            check(reply.status == 200, "SOAP list succeeds");
            listing = Protocol.xml(reply.body).getElementsByTagName("AppListing").item(0).getTextContent();
        }
        Document listed = Protocol.xml(listing);
        String appNS = "urn:schemas-upnp-org:tmapplicationserver:applist-1-0";
        Element icon = (Element)listed.getElementsByTagNameNS(appNS, "icon").item(0);
        check(icon != null, "VNC listing includes icon");
        check(icon.getElementsByTagNameNS(appNS, "url").item(0).getTextContent().equals(LabIcon.PATH), "signed icon URL matches actual endpoint");
        check(icon.getElementsByTagNameNS(appNS, "depth").item(0).getTextContent().equals("24"), "RGB24 icon advertised");
        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new ByteArrayInputStream(LabIcon.png()));
        check(image != null && image.getWidth() == 128 && image.getHeight() == 128 && image.getColorModel().getPixelSize() == 24, "real RGB24 128x128 PNG");
        if (args.length == 0) {
            java.net.InetAddress loop = java.net.InetAddress.getByName("127.0.0.1");
            try (DiscoveryServer server = new DiscoveryServer("icon-http", java.net.NetworkInterface.getByInetAddress(loop), loop, 0, message -> {}, true)) {
                server.start();
                java.net.HttpURLConnection connection = (java.net.HttpURLConnection)new java.net.URL("http://127.0.0.1:" + server.port() + LabIcon.PATH).openConnection();
                connection.setConnectTimeout(3000); connection.setReadTimeout(3000);
                check(connection.getResponseCode() == 200 && "image/png".equals(connection.getContentType()), "icon HTTP status and binary MIME");
                ByteArrayOutputStream received = new ByteArrayOutputStream();
                try (InputStream in = connection.getInputStream()) {
                    byte[] bytes = new byte[1024]; for (int n; (n = in.read(bytes)) != -1;) received.write(bytes, 0, n);
                }
                check(Arrays.equals(received.toByteArray(), LabIcon.png()), "HTTP sends exact PNG bytes");
                check(connection.getContentLength() == LabIcon.png().length, "binary content length exact");
                connection.disconnect();
            }
        }
        check(verify(listing), "independent XML signature verification");
        check(!verify(listing.replace("MirrorLink Lab static test", "Altered application name")), "tampered listing rejected");
        System.out.println("PASS: dummy X509 parses/self-verifies, app-list XMLDSig verifies, tampering rejected; productionTrust=false DAP=false");
    }
}
