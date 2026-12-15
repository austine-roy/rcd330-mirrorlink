package dev.mirrorlink.lab;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.w3c.dom.*;

public final class LifecycleTest {
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static String request(String base, String action, String args) throws Exception {
        HttpURLConnection c = (HttpURLConnection)new URL(base + "/TmApplicationServer/control").openConnection();
        c.setConnectTimeout(3000); c.setReadTimeout(3000); c.setDoOutput(true);
        c.setRequestProperty("SOAPAction", "\"" + Protocol.APP + "#" + action + "\"");
        String xml = "<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><u:" + action + " xmlns:u='" + Protocol.APP + "'>" + args + "</u:" + action + "></s:Body></s:Envelope>";
        try (OutputStream out = c.getOutputStream()) { out.write(xml.getBytes(StandardCharsets.UTF_8)); }
        InputStream in = c.getResponseCode() == 200 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream stream = in) { byte[] b = new byte[2048]; for (int n; (n = stream.read(b)) != -1;) out.write(b,0,n); }
        c.disconnect(); return out.toString("UTF-8");
    }
    static String status(String base, String id) throws Exception {
        Document response = Protocol.xml(request(base,"GetApplicationStatus","<AppID>"+id+"</AppID>"));
        String inner = response.getElementsByTagName("AppStatus").item(0).getTextContent();
        return Protocol.xml(inner).getElementsByTagNameNS("urn:schemas-upnp-org:tmapplicationserver:appstatus-1-0","statusType").item(0).getTextContent();
    }
    static Socket connect(URI uri) throws Exception {
        Socket socket = new Socket(uri.getHost(),uri.getPort()); socket.setSoTimeout(3000);
        DataInputStream in = new DataInputStream(socket.getInputStream()); OutputStream out = socket.getOutputStream();
        byte[] b = new byte[12]; in.readFully(b);
        out.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII)); out.flush();
        in.readFully(new byte[2]); out.write(1);out.flush();check(in.readInt()==0,"security result");
        out.write(1);out.flush();b=new byte[24];in.readFully(b);
        int size = java.nio.ByteBuffer.wrap(b,20,4).getInt(); in.readFully(new byte[size]);
        return socket;
    }
    public static void main(String[] args) throws Exception {
        InetAddress loop=InetAddress.getByName("127.0.0.1");
        try (DiscoveryServer server = new DiscoveryServer("lifecycle", NetworkInterface.getByInetAddress(loop),loop,0, message -> {},true)) {
            server.start();String base="http://127.0.0.1:"+server.port();
            check(status(base,"*").equals("Notrunning"),"not running before launch");
            String app="<AppID>0x00000001</AppID><ProfileID>0</ProfileID>";
            String response=request(base,"LaunchApplication",app);
            URI uri=new URI(Protocol.xml(response).getElementsByTagName("AppURI").item(0).getTextContent());
            check(status(base,"0x1").equals("Background"),"launched awaiting display");
            try(Socket viewer=connect(uri)) {
                // The server marks readiness just after writing ServerInit.
                for(int i=0;i<20 && !status(base,"0x1").equals("Foreground");i++)Thread.sleep(10);
                check(status(base,"0x1").equals("Foreground"),"actual RFB readiness reflected");
                check(request(base,"TerminateApplication",app).contains("<TerminationResult>true"),"termination succeeds");
                check(viewer.getInputStream().read()==-1,"termination closes actual display connection");
            }
            check(status(base,"*").equals("Notrunning"),"not running after termination");
            check(request(base,"TerminateApplication",app).contains("<TerminationResult>true"),"termination idempotent");
            try(Socket denied=new Socket(uri.getHost(),uri.getPort())) {denied.setSoTimeout(3000);check(denied.getInputStream().read()==-1,"terminated app refuses new viewers");}
            check(request(base,"TerminateApplication",app.replace("<ProfileID>0","<ProfileID>1")).contains("830"),"wrong profile rejected");
            check(request(base,"GetApplicationStatus","<AppID>0x2</AppID>").contains("810"),"unknown application rejected");
            request(base,"LaunchApplication",app);
            try(Socket relaunched=connect(uri)) {check(relaunched.isConnected(),"relaunch uses live endpoint");}
        }
        System.out.println("PASS: actual launch/status/RFB/terminate/idempotence/deny/relaunch lifecycle");
    }
}
