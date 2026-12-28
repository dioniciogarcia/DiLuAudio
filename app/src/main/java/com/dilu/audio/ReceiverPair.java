package com.dilu.audio;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Persistent single-receiver pairing. Credentials are app-private and excluded from backup. */
final class ReceiverPair {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("dilu",Context.MODE_PRIVATE);}
    static String token(){byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);StringBuilder b=new StringBuilder();for(byte x:bytes)b.append(String.format(java.util.Locale.US,"%02x",x&255));return b.toString();}
    static boolean valid(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
    static boolean equal(String a,String b){return !a.isEmpty()&&MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8),b.getBytes(StandardCharsets.UTF_8));}
    static String id(Context c){SharedPreferences p=prefs(c);String id=p.getString("receiverId","");if(id.isEmpty()){id=UUID.randomUUID().toString();p.edit().putString("receiverId",id).apply();}return id;}
    /** Worker-thread discovery; only a receiver advertising our saved ID gets authenticated. */
    static String discover(Context c,String id,String token){
        if(id.isEmpty()||!valid(token))return "";
        NsdManager nsd=(NsdManager)c.getSystemService(Context.NSD_SERVICE);
        if(nsd==null)return "";
        CountDownLatch done=new CountDownLatch(1);
        LinkedBlockingQueue<String> hosts=new LinkedBlockingQueue<>();
        AtomicBoolean resolving=new AtomicBoolean();
        NsdManager.DiscoveryListener listener=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String s){}
            public void onDiscoveryStopped(String s){}
            public void onStartDiscoveryFailed(String s,int e){done.countDown();}
            public void onStopDiscoveryFailed(String s,int e){}
            public void onServiceLost(NsdServiceInfo i){}
            public void onServiceFound(NsdServiceInfo i){
                if(!resolving.compareAndSet(false,true))return;
                try{nsd.resolveService(i,new NsdManager.ResolveListener(){
                    public void onResolveFailed(NsdServiceInfo x,int e){resolving.set(false);}
                    public void onServiceResolved(NsdServiceInfo x){
                        resolving.set(false);byte[] attr=x.getAttributes().get("id");
                        if(attr!=null&&id.equals(new String(attr,StandardCharsets.UTF_8))&&x.getHost()!=null)hosts.offer(x.getHost().getHostAddress());
                    }
                });}catch(Exception e){resolving.set(false);}
            }
        };
        try{
            nsd.discoverServices("_dilu._tcp.",NsdManager.PROTOCOL_DNS_SD,listener);
            long until=android.os.SystemClock.elapsedRealtime()+5500;
            while(done.getCount()>0&&android.os.SystemClock.elapsedRealtime()<until){
                String host=hosts.poll(250,TimeUnit.MILLISECONDS);
                if(host!=null)try{if(id.equals(Core.request(host,token,Core.j("op","hello")).optString("receiverId")))return host;}catch(Exception ignored){}
            }
        }catch(Exception ignored){}finally{try{nsd.stopServiceDiscovery(listener);}catch(Exception ignored){}}
        return "";
    }
}
