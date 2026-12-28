package com.dilu.audio;
import android.app.Activity;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
import android.net.nsd.*;
import androidx.media3.common.Player;
import androidx.media3.common.C;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.media3.common.util.UnstableApi;
import androidx.annotation.OptIn;
import org.json.JSONObject;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;

@OptIn(markerClass=UnstableApi.class)
public class TvActivity extends Activity {
    ExoPlayer p; Handler h=new Handler(Looper.getMainLooper()); TextView overlay; Button updateButton; ServerSocket server;
    volatile boolean closed; String pin=String.format(Locale.US,"%06d",new SecureRandom().nextInt(1000000)); long lastContact, generation; boolean active;
    Runnable scheduled; NsdManager nsd; NsdManager.RegistrationListener registration;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        p=Core.player(this,false);
        FrameLayout f=new FrameLayout(this); f.setBackgroundColor(Color.BLACK);
        PlayerView v=new PlayerView(this);v.setPlayer(p);v.setUseController(false);f.addView(v,new FrameLayout.LayoutParams(-1,-1));
        overlay=new TextView(this);overlay.setTextSize(22);overlay.setGravity(Gravity.CENTER);overlay.setTextColor(0xffd9f0e6);
        overlay.setBackgroundColor(0xee111a1c);f.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        updateButton=new Button(this);updateButton.setText("Check for updates");updateButton.setAllCaps(false);updateButton.setFocusable(true);updateButton.setOnClickListener(vw->Updater.check(this));FrameLayout.LayoutParams buttonParams=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);buttonParams.bottomMargin=(int)(24*getResources().getDisplayMetrics().density);f.addView(updateButton,buttonParams);setContentView(f);waiting();updateButton.requestFocus();
        new Thread(this::serve,"DiLu receiver").start();
        try {nsd=(NsdManager)getSystemService(NSD_SERVICE);NsdServiceInfo info=new NsdServiceInfo();info.setServiceName("DiLu Audio TV");info.setServiceType("_dilu._tcp.");info.setPort(Core.PORT);
          registration=new NsdManager.RegistrationListener(){public void onServiceRegistered(NsdServiceInfo x){}public void onRegistrationFailed(NsdServiceInfo x,int e){}public void onServiceUnregistered(NsdServiceInfo x){}public void onUnregistrationFailed(NsdServiceInfo x,int e){}};
          nsd.registerService(info,NsdManager.PROTOCOL_DNS_SD,registration);
        }catch(Exception ignored){}
        h.post(watch);
    }
    String ip(){try{for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))for(InetAddress a:Collections.list(n.getInetAddresses()))if(a instanceof Inet4Address&&!a.isLoopbackAddress()&&a.isSiteLocalAddress())return a.getHostAddress();}catch(Exception ignored){}return "Check network settings";}
    void waiting(){updateButton.setVisibility(View.VISIBLE);updateButton.requestFocus();overlay.setVisibility(View.VISIBLE);overlay.setText("DiLu Audio TV\n\nReady to connect\n\nIP address   "+ip()+"\nPairing code   "+pin+"\n\nOpen DiLu Audio on your phone");}
    Runnable watch=new Runnable(){public void run(){
        if(closed)return;
        if(active&&Core.now()-lastContact>3500){cancel();p.pause();p.setPlaybackSpeed(1f);overlay.setVisibility(View.VISIBLE);overlay.setText("Connection interrupted\nWaiting for your phone…");}
        if(active&&Core.now()-lastContact<=3500){
            if(p.getPlayerError()!=null){overlay.setVisibility(View.VISIBLE);overlay.setText("Video playback error\n"+p.getPlayerError().getErrorCodeName());}
            else if(p.isPlaying()||p.getPlaybackState()==Player.STATE_READY){overlay.setVisibility(View.GONE);}
            else if(p.getPlaybackState()==Player.STATE_BUFFERING){overlay.setVisibility(View.VISIBLE);overlay.setText("Preparing video\n"+Core.buffer(p)/1000+" seconds buffered");}
        }
        h.postDelayed(this,250);
    }};
    void cancel(){if(scheduled!=null)h.removeCallbacks(scheduled);scheduled=null;}
    JSONObject status(){return Core.j("ok",true,"clock",Core.now(),"pos",p.getCurrentPosition(),"buffer",Core.buffer(p),"ready",p.getPlaybackState()==Player.STATE_READY,"ended",p.getPlaybackState()==Player.STATE_ENDED,"playing",p.isPlaying(),"pending",scheduled!=null||p.getPlayWhenReady(),"video",Core.videoInfo(p.getVideoFormat()),"subtitles",Core.tracks(p,C.TRACK_TYPE_TEXT),"duration",p.getDuration(),"complete",p.getBufferedPercentage()==100,"error",p.getPlayerError()==null?"":p.getPlayerError().getErrorCodeName());}
    JSONObject command(JSONObject req){
        if(!pin.equals(req.optString("pin")))return Core.j("ok",false,"error","Incorrect pairing code");
        String op=req.optString("op");if(!"load".equals(op)&&!"status".equals(op)&&req.optLong("session")!=generation)return Core.j("ok",false,"error","Playback session changed");lastContact=Core.now();
        switch(op){
          case "load":
            if(!Core.valid(req.optString("url"))&&!Core.CALIBRATION.equals(req.optString("url")))return Core.j("ok",false,"error","Invalid URL");
            if(!Core.safeSubtitle(req.optString("url"),req.optString("subtitle"),req.optJSONObject("headers")))return Core.j("ok",false,"error","External subtitle must be a valid SRT/VTT URL; authenticated streams require matching origin");
            cancel();active=true;updateButton.setVisibility(View.GONE);generation=req.optLong("session");overlay.setVisibility(View.VISIBLE);overlay.setText("Preparing video…");
            Core.choose(p,C.TRACK_TYPE_TEXT,-2,0);Core.load(p,this,req.optString("url"),req.optString("title"),req.optJSONObject("headers"),req.optLong("pos"),req.optString("subtitle"));break;
          case "subtitle": if(!Core.choose(p,C.TRACK_TYPE_TEXT,req.optInt("group",-1),req.optInt("track",0)))return Core.j("ok",false,"error","Subtitle track unavailable");break;
          case "status": break;
          case "stop": cancel();p.stop();p.clearMediaItems();active=false;waiting();break;
          case "pause": cancel();p.pause();p.setPlaybackSpeed(1f);break;
          case "seek": cancel();p.pause();p.setPlaybackSpeed(1f);p.seekTo(Math.max(0,req.optLong("pos")));break;
          case "go":
            cancel();p.setPlaybackSpeed(1f);
            long delay=Math.max(0,req.optLong("at")-Core.now());
            if(delay>5000)return Core.j("ok",false,"error","Invalid start time");
            scheduled=()->{scheduled=null;if(active&&Core.now()-lastContact<3500)p.play();};h.postDelayed(scheduled,delay);break;
          case "speed": float s=(float)req.optDouble("speed",1);p.setPlaybackSpeed(Math.min(1.03f,Math.max(.97f,s)));break;
          default:return Core.j("ok",false,"error","Unknown command");
        }
        JSONObject result=status();try{result.put("session",generation);}catch(Exception ignored){}return result;
    }
    void serve(){
        try(ServerSocket ss=new ServerSocket(Core.PORT)){server=ss;while(!closed){try(Socket s=ss.accept()){s.setSoTimeout(1800);
            BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));String line=r.readLine();if(line==null||line.length()>65000)continue;
            JSONObject req=new JSONObject(line);FutureTask<JSONObject> task=new FutureTask<>(()->command(req));h.post(task);
            JSONObject out=task.get(1500,TimeUnit.MILLISECONDS);BufferedWriter w=new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8));w.write(out.toString());w.newLine();w.flush();
        }catch(Exception ignored){}}}catch(Exception e){if(!closed)h.post(()->overlay.setText("Receiver unavailable. Restart DiLu Audio TV."));}
    }
    @Override protected void onDestroy(){closed=true;cancel();h.removeCallbacksAndMessages(null);try{if(server!=null)server.close();}catch(Exception ignored){}try{if(registration!=null)nsd.unregisterService(registration);}catch(Exception ignored){}p.release();super.onDestroy();}
}
