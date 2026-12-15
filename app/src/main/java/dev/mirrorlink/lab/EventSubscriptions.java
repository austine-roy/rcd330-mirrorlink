package dev.mirrorlink.lab;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Small, local-peer-only GENA publisher; subscriptions never outlive the server. */
public final class EventSubscriptions implements AutoCloseable {
    public static final class Reply {
        public final int code; public final Map<String,String> headers = new LinkedHashMap<>();
        private final Runnable activate;
        Reply(int code, Runnable activate) { this.code=code; this.activate=activate; }
        public void afterResponse() { if(activate!=null)activate.run(); }
    }
    private static final class Entry {
        String sid,path; InetAddress peer; URI callback; long deadline,seq;
        boolean active,busy; Map<String,String> previous;
    }
    private final Map<String,Entry> entries = new LinkedHashMap<>();
    private final Set<Socket> sockets = Collections.newSetFromMap(new ConcurrentHashMap<Socket,Boolean>());
    private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
    private final ThreadPoolExecutor deliveries=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8));
    private final Function<Boolean,Map<String,String>> state;
    private final Consumer<String> log;
    private final InetAddress local;
    private boolean closed;
    public EventSubscriptions(InetAddress local, Function<Boolean,Map<String,String>> state, Consumer<String> log) {
        this.local=local; this.state=state; this.log=log;
        timer.scheduleWithFixedDelay(this::poll,100,200,TimeUnit.MILLISECONDS);
    }
    private static boolean validPath(String path) {return path.equals("/TmApplicationServer/events")||path.equals("/TmClientProfile/events");}
    private void expire() {long now=System.nanoTime(); entries.values().removeIf(e->now>=e.deadline);}
    public synchronized Reply handle(String method,String path,InetAddress peer,Map<String,String> headers) {
        if(closed)return new Reply(503,null);
        if(!validPath(path))return new Reply(404,null);
        expire();
        String sid=headers.get("sid");
        if(method.equals("UNSUBSCRIBE")) {
            if(headers.containsKey("callback")||headers.containsKey("nt")||headers.containsKey("timeout"))return new Reply(400,null);
            Entry old=entries.get(sid);
            if(old==null||!old.peer.equals(peer)||!old.path.equals(path))return new Reply(412,null);
            entries.remove(sid);return new Reply(200,null);
        }
        int seconds=180;
        String timeout=headers.get("timeout");
        if(timeout!=null&&!timeout.equalsIgnoreCase("Second-infinite")) {
            if(!timeout.matches("(?i)Second-[0-9]{1,9}"))return new Reply(400,null);
            long value=Long.parseLong(timeout.substring(7));
            if(value<1)return new Reply(400,null);seconds=(int)Math.min(180,value);
        }
        Entry entry;
        if(sid!=null) {
            if(headers.containsKey("callback")||headers.containsKey("nt"))return new Reply(400,null);
            entry=entries.get(sid);
            if(entry==null||!entry.peer.equals(peer)||!entry.path.equals(path))return new Reply(412,null);
        } else {
            if(!"upnp:event".equalsIgnoreCase(headers.get("nt")))return new Reply(412,null);
            if(entries.size()>=8)return new Reply(503,null);
            URI uri;
            try {
                String raw=headers.get("callback");
                if(raw==null||raw.length()>256||!raw.startsWith("<")||!raw.endsWith(">"))throw new IllegalArgumentException();
                uri=new URI(raw.substring(1,raw.length()-1));
                // Require exactly the requester's literal IPv4 address. No DNS,
                // redirects, userinfo, alternate hosts, or off-interface callbacks.
                if(!"http".equalsIgnoreCase(uri.getScheme())||!peer.getHostAddress().equals(uri.getHost())
                    ||!(peer instanceof Inet4Address)||uri.getUserInfo()!=null||uri.getFragment()!=null
                    ||uri.getPort()==0||uri.getPort()>65535||uri.getRawPath()==null||uri.getRawPath().length()>160)
                    throw new IllegalArgumentException();
            }catch(Exception bad){return new Reply(412,null);}
            entry=new Entry();entry.sid="uuid:"+UUID.randomUUID();entry.path=path;entry.peer=peer;entry.callback=uri;
            entries.put(entry.sid,entry);
        }
        entry.deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        final Entry accepted=entry;
        Reply result=new Reply(200,sid==null?()->{synchronized(this){if(entries.get(accepted.sid)==accepted)accepted.active=true;}}:null);
        result.headers.put("SID",entry.sid);result.headers.put("TIMEOUT","Second-"+seconds);
        result.headers.put("DATE",java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)));
        return result;
    }
    private synchronized void poll() {
        if(closed)return;expire();
        for(Entry entry:new ArrayList<>(entries.values())) {
            if(!entry.active||entry.busy)continue;
            Map<String,String> next=state.apply(entry.path.contains("TmClientProfile"));
            Map<String,String> changed=new LinkedHashMap<>();
            for(Map.Entry<String,String> item:next.entrySet()) {
                String key=item.getKey();if(key.startsWith("_"))continue;
                if(entry.previous==null||!Objects.equals(item.getValue(),entry.previous.get(key))
                    ||!Objects.equals(next.get("_"+key),entry.previous.get("_"+key)))changed.put(key,item.getValue());
            }
            if(changed.isEmpty())continue;
            entry.busy=true;
            try {deliveries.execute(()->deliver(entry,next,changed));}
            catch(RejectedExecutionException full){entry.busy=false;entries.remove(entry.sid);log.accept("EVENT_DROP queue-full");}
        }
    }
    private void deliver(Entry entry,Map<String,String> next,Map<String,String> values) {
        try(Socket socket=new Socket()) {
            synchronized(this){if(closed||entries.get(entry.sid)!=entry||System.nanoTime()>=entry.deadline)return; sockets.add(socket);}
            socket.bind(new InetSocketAddress(local,0));socket.setSoTimeout(1500);
            socket.connect(new InetSocketAddress(entry.peer,entry.callback.getPort()<0?80:entry.callback.getPort()),1500);
            synchronized(this){if(closed||entries.get(entry.sid)!=entry||System.nanoTime()>=entry.deadline)return;}
            StringBuilder xml=new StringBuilder("<e:propertyset xmlns:e=\"urn:schemas-upnp-org:event-1-0\">");
            for(Map.Entry<String,String> property:values.entrySet())xml.append("<e:property><").append(property.getKey()).append('>')
                .append(Protocol.escape(property.getValue())).append("</").append(property.getKey()).append("></e:property>");
            byte[] body=xml.append("</e:propertyset>").toString().getBytes(StandardCharsets.UTF_8);
            String path=entry.callback.getRawPath();if(path.isEmpty())path="/";
            if(entry.callback.getRawQuery()!=null)path+="?"+entry.callback.getRawQuery();
            String header="NOTIFY "+path+" HTTP/1.1\r\nHOST: "+entry.peer.getHostAddress()+":"+(entry.callback.getPort()<0?80:entry.callback.getPort())
                +"\r\nCONTENT-TYPE: text/xml; charset=utf-8\r\nNT: upnp:event\r\nNTS: upnp:propchange\r\nSID: "+entry.sid+"\r\nSEQ: "+entry.seq
                +"\r\nCONTENT-LENGTH: "+body.length+"\r\nCONNECTION: close\r\n\r\n";
            socket.getOutputStream().write(header.getBytes(StandardCharsets.US_ASCII));socket.getOutputStream().write(body);socket.getOutputStream().flush();
            ByteArrayOutputStream first=new ByteArrayOutputStream();
            for(int ch;(ch=socket.getInputStream().read())!=-1&&ch!='\n';){if(first.size()>=1024)throw new IOException("Response line limit");first.write(ch);}
            if(!first.toString("US-ASCII").matches("HTTP/1\\.[01] 200(?: .*)?\\r?"))throw new IOException("Callback response");
            synchronized(this){if(entries.get(entry.sid)==entry){entry.previous=next;entry.seq=entry.seq==0xffffffffL?1:entry.seq+1;}}
            log.accept("EVENT_DELIVERED service="+(entry.path.contains("TmClientProfile")?"profile":"app"));
        }catch(Exception failed){synchronized(this){entries.remove(entry.sid);}log.accept("EVENT_DROP delivery-failed");}
        finally {sockets.removeIf(Socket::isClosed); synchronized(this){entry.busy=false;}}
    }
    public synchronized int size(){expire();return entries.size();}
    public synchronized void close(){closed=true;entries.clear();timer.shutdownNow();deliveries.shutdownNow();for(Socket socket:sockets)try{socket.close();}catch(IOException ignored){}sockets.clear();}
}
