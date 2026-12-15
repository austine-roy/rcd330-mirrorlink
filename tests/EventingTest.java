package dev.mirrorlink.lab;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class EventingTest {
    static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    static String line(InputStream in)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();for(int c;(c=in.read())!=-1;){if(c=='\n')return b.toString("UTF-8").trim();if(b.size()>4096)throw new IOException();b.write(c);}throw new EOFException();}
    static final class Message {
        String first,body;Map<String,String> headers=new HashMap<>();
        Message(InputStream in)throws Exception{first=line(in);for(String s;!(s=line(in)).isEmpty();){int at=s.indexOf(':');headers.put(s.substring(0,at).toLowerCase(Locale.ROOT),s.substring(at+1).trim());}
            int n=Integer.parseInt(headers.getOrDefault("content-length","0"));check(n<=8192,"bounded packet");byte[] b=new byte[n];new DataInputStream(in).readFully(b);body=new String(b,StandardCharsets.UTF_8);}
    }
    static Message exchange(int port,String method,String path,Map<String,String> headers,String body)throws Exception{
        try(Socket s=new Socket("127.0.0.1",port)){s.setSoTimeout(4000);byte[] data=body.getBytes(StandardCharsets.UTF_8);
            StringBuilder h=new StringBuilder(method+" "+path+" HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\nContent-Length: "+data.length+"\r\n");
            for(Map.Entry<String,String> item:headers.entrySet())h.append(item.getKey()).append(": ").append(item.getValue()).append("\r\n");
            s.getOutputStream().write(h.append("\r\n").toString().getBytes(StandardCharsets.US_ASCII));s.getOutputStream().write(data);return new Message(s.getInputStream());}
    }
    static Map<String,String> map(String...pairs){Map<String,String> out=new HashMap<>();for(int i=0;i<pairs.length;i+=2)out.put(pairs[i],pairs[i+1]);return out;}
    static final class Callback implements AutoCloseable {
        final ServerSocket server;final BlockingQueue<Message> received=new LinkedBlockingQueue<>();volatile boolean reject;
        Callback()throws Exception{server=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"));new Thread(()->{
            while(!server.isClosed())try(Socket s=server.accept()){s.setSoTimeout(3000);Message m=new Message(s.getInputStream());
                s.getOutputStream().write(("HTTP/1.1 "+(reject?"500 Error":"200 OK")+"\r\nContent-Length: 0\r\n\r\n").getBytes(StandardCharsets.US_ASCII));received.add(m);
            }catch(Exception error){if(!server.isClosed())throw new RuntimeException(error);}
        },"callback-test").start();}
        String url(){return "<http://127.0.0.1:"+server.getLocalPort()+"/events>";}
        Message take()throws Exception{Message m=received.poll(4,TimeUnit.SECONDS);check(m!=null,"notification received");check(m.first.equals("NOTIFY /events HTTP/1.1"),"actual NOTIFY");Protocol.xml(m.body);return m;}
        public void close()throws Exception{server.close();}
    }
    static String control(int port,String service,String action,String args)throws Exception{
        String body="<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body><u:"+action+" xmlns:u='"+service+"'>"+args+"</u:"+action+"></s:Body></s:Envelope>";
        Message m=exchange(port,"POST","/"+(service.equals(Protocol.APP)?"TmApplicationServer":"TmClientProfile")+"/control",map("SOAPAction","\""+service+"#"+action+"\""),body);
        check(m.first.contains("200"),"SOAP success");return m.body;
    }
    public static void main(String[] args)throws Exception{
        InetAddress loop=InetAddress.getByName("127.0.0.1");String path="/TmApplicationServer/events";
        try(Callback callback=new Callback();DiscoveryServer server=new DiscoveryServer("events",NetworkInterface.getByInetAddress(loop),loop,0,m->{},true)){
            server.start();int port=server.port();
            check(exchange(port,"SUBSCRIBE",path,map("NT","upnp:event","CALLBACK","<http://192.0.2.1:80/>") ,"").first.contains("412"),"off-peer callback rejected");
            check(exchange(port,"SUBSCRIBE",path,map("NT","upnp:event","CALLBACK","<http://localhost:80/>") ,"").first.contains("412"),"DNS callback rejected");
            check(exchange(port,"SUBSCRIBE","/missing",map(),"").first.contains("404"),"unknown endpoint rejected");
            Message sub=exchange(port,"SUBSCRIBE",path,map("NT","upnp:event","CALLBACK",callback.url(),"TIMEOUT","Second-1800"),"");
            check(sub.first.contains("200")&&sub.headers.get("timeout").equals("Second-180"),"bounded subscription duration");String sid=sub.headers.get("sid");
            Message initial=callback.take();check(initial.headers.get("seq").equals("0")&&initial.headers.get("sid").equals(sid),"initial sequence/SID");
            check(initial.body.contains("<AppListUpdate>0x1")&&initial.body.contains("<AppStatusUpdate>0x1"),"initial all evented app variables");
            check(exchange(port,"SUBSCRIBE",path,map("SID",sid,"TIMEOUT","Second-180"),"").headers.get("sid").equals(sid),"renewal preserves SID");
            check(callback.received.poll(350,TimeUnit.MILLISECONDS)==null,"renewal/unchanged state sends no spurious initial event");
            check(exchange(port,"SUBSCRIBE",path,map("SID",sid,"CALLBACK",callback.url()),"").first.contains("400"),"renew callback replacement forbidden");
            String app="<AppID>0x1</AppID><ProfileID>0</ProfileID>";
            String launched=control(port,Protocol.APP,"LaunchApplication",app);
            Message background=callback.take();check(background.headers.get("seq").equals("1")&&background.body.contains("AppStatusUpdate")&&!background.body.contains("AppListUpdate"),"launch status-only delta");
            URI uri=new URI(Protocol.xml(launched).getElementsByTagName("AppURI").item(0).getTextContent());
            try(Socket display=LifecycleTest.connect(uri)){
                check(callback.take().headers.get("seq").equals("2"),"actual viewer readiness event");
                control(port,Protocol.APP,"TerminateApplication",app);
                check(callback.take().headers.get("seq").equals("3"),"termination event order");
                check(display.getInputStream().read()==-1,"termination really closes viewer");
            }
            check(exchange(port,"UNSUBSCRIBE",path,map("SID",sid),"").first.contains("200"),"unsubscribe succeeds");
            control(port,Protocol.APP,"LaunchApplication",app);
            check(callback.received.poll(350,TimeUnit.MILLISECONDS)==null,"no event after cancellation");
            String pp="/TmClientProfile/events";
            Message profile=exchange(port,"SUBSCRIBE",pp,map("NT","upnp:event","CALLBACK",callback.url()),"");
            check(callback.take().body.contains("<UnusedProfileIDs>0"),"initial profile variable");
            control(port,Protocol.PROFILE,"SetClientProfile","<ProfileID>0</ProfileID><ClientProfile>&lt;clientProfile/&gt;</ClientProfile>");
            check(callback.take().body.contains("<UnusedProfileIDs></UnusedProfileIDs>"),"profile allocation notification");
            control(port,Protocol.PROFILE,"SetClientProfile","<ProfileID>0</ProfileID><ClientProfile></ClientProfile>");
            check(callback.take().body.contains("<UnusedProfileIDs>0"),"profile reset notification");
            check(exchange(port,"UNSUBSCRIBE",path,map("SID",profile.headers.get("sid")),"").first.contains("412"),"SID bound to service endpoint");
            server.close();check(callback.received.poll(350,TimeUnit.MILLISECONDS)==null,"shutdown cancels delivery");
        }
        try(Callback cb=new Callback();EventSubscriptions events=new EventSubscriptions(loop,p->Collections.singletonMap("AppStatusUpdate","0x1"),m->{})){
            EventSubscriptions.Reply expired=events.handle("SUBSCRIBE",path,loop,map("nt","upnp:event","callback",cb.url(),"timeout","Second-1"));
            Thread.sleep(1150);check(events.handle("SUBSCRIBE",path,loop,map("sid",expired.headers.get("SID"))).code==412,"expired SID cannot renew");
            for(int i=0;i<8;i++)check(events.handle("SUBSCRIBE",path,loop,map("nt","upnp:event","callback",cb.url())).code==200,"bounded slots available");
            check(events.handle("SUBSCRIBE",path,loop,map("nt","upnp:event","callback",cb.url())).code==503,"subscriber limit enforced");
            events.close();check(events.size()==0,"close drops subscriptions");
        }
        try(Callback cb=new Callback();EventSubscriptions events=new EventSubscriptions(loop,p->Collections.singletonMap("AppStatusUpdate","0x1"),m->{})){
            cb.reject=true;events.handle("SUBSCRIBE",path,loop,map("nt","upnp:event","callback",cb.url())).afterResponse();cb.take();
            for(int i=0;i<50&&events.size()!=0;i++)Thread.sleep(20);check(events.size()==0,"failed callback dropped without retry loop");
        }
        System.out.println("PASS: GENA initial/delta/sequence/renew/cancel/expiry/profile/peer-binding/limits/failure/shutdown");
    }
}
