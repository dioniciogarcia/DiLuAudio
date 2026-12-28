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
    ExoPlayer p; Handler h=new Handler(Looper.getMainLooper()); ServerSocket server;
    volatile boolean closed; String pin=String.format(Locale.US,"%06d",new SecureRandom().nextInt(1000000)); String receiverId, pairedToken; long lastContact, generation; boolean active;
    Runnable scheduled; NsdManager nsd; NsdManager.RegistrationListener registration;
    static final int VIDEO=0, PAIRING=1, PREPARING=2, NOTICE=3;
    View[] screens; int showing=-1; View updateButton; TextView address, movie, loaded, noticeTitle, noticeText; Ui.ProgressLine progress; boolean started; long stalledAt, goal=Core.START_MS;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894);
        receiverId=ReceiverPair.id(this);pairedToken=ReceiverPair.prefs(this).getString("pairedToken","");
        p=Core.player(this,false);
        FrameLayout f=new FrameLayout(this); f.setBackgroundColor(Color.BLACK);
        PlayerView v=new PlayerView(this);v.setPlayer(p);v.setUseController(false);f.addView(v,new FrameLayout.LayoutParams(-1,-1));
        screens=new View[]{null,pairingScreen(),preparingScreen(),noticeScreen()};
        for(int i=1;i<screens.length;i++){screens[i].setVisibility(View.GONE);f.addView(screens[i],new FrameLayout.LayoutParams(-1,-1));}
        setContentView(f);waiting();
        new Thread(this::serve,"DiLu receiver").start();
        try {nsd=(NsdManager)getSystemService(NSD_SERVICE);NsdServiceInfo info=new NsdServiceInfo();info.setServiceName("DiLu Audio TV");info.setServiceType("_dilu._tcp.");info.setPort(Core.PORT);info.setAttribute("id",receiverId);
          registration=new NsdManager.RegistrationListener(){public void onServiceRegistered(NsdServiceInfo x){}public void onRegistrationFailed(NsdServiceInfo x,int e){}public void onServiceUnregistered(NsdServiceInfo x){}public void onUnregistrationFailed(NsdServiceInfo x,int e){}};
          nsd.registerService(info,NsdManager.PROTOCOL_DNS_SD,registration);
        }catch(Exception ignored){}
        h.post(watch);
    }
    String ip(){try{for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))for(InetAddress a:Collections.list(n.getInetAddresses()))if(a instanceof Inet4Address&&!a.isLoopbackAddress()&&a.isSiteLocalAddress())return a.getHostAddress();}catch(Exception ignored){}return "Check network settings";}
    /** Changes only when the state does, so the remote's focus never jumps. */
    void show(int state){
        if(showing==state)return;showing=state;
        for(int i=1;i<screens.length;i++)screens[i].setVisibility(i==state?View.VISIBLE:View.GONE);
        if(state==PAIRING)updateButton.requestFocus();
    }
    void waiting(){address.setText(ip());show(PAIRING);}
    void notice(String title,String text){Ui.setText(noticeTitle,title);Ui.setText(noticeText,text);show(NOTICE);}
    void preparing(){
        long ready=Core.buffer(p);Ui.setText(loaded,ready/1000+(ready/1000==1?" second loaded":" seconds loaded"));
        progress.set(p.getBufferedPercentage()==100?goal:ready,goal);show(PREPARING);
    }
    LinearLayout screen(){
        LinearLayout l=Ui.col(this);l.setBackgroundColor(getColor(R.color.bg));l.setPadding(Ui.dp(this,54),Ui.dp(this,42),Ui.dp(this,54),Ui.dp(this,54));
        LinearLayout brand=Ui.row(this);brand.addView(new LogoMarkView(this,getColor(R.color.accent),33));Ui.gap(brand,10);brand.addView(Ui.text(this,"DiLu Audio",20,26,800,R.color.ink));Ui.add(l,brand,0);return l;
    }
    View pairingScreen(){
        LinearLayout l=screen();l.setBackground(null);l.setPadding(l.getPaddingLeft(),l.getPaddingTop(),l.getPaddingRight(),Ui.dp(this,36));
        Ui.add(l,Ui.text(this,"Type this code on your phone",30,38,700,R.color.ink),48);
        TextView code=Ui.text(this,pin.substring(0,3)+" "+pin.substring(3),114,128,800,R.color.accent);code.setSingleLine();code.setContentDescription("Pairing code "+pin.replaceAll("(.)","$1 ").trim());Ui.add(l,code,6);
        Ui.add(l,Ui.text(this,"Open DiLu Audio on your phone and choose this TV.",18,27,500,R.color.muted),10);
        LinearLayout help=Ui.row(this);help.addView(Ui.text(this,"Phone can\u2019t find it? Use the address ",18,27,500,R.color.muted));address=Ui.text(this,"",18,27,700,R.color.ink);help.addView(address);Ui.add(l,help,0);
        Ui.spring(l,8);
        LinearLayout foot=Ui.row(this);foot.setClipChildren(false);l.setClipChildren(false);l.setClipToPadding(false);updateButton=Ui.tvButton(this,"Check for updates",R.drawable.ic_update,()->Updater.check(this));LinearLayout.LayoutParams bp=Ui.size(-2,-2);bp.setMarginStart(-Ui.dp(this,6));foot.addView(updateButton,bp);Ui.gap(foot,12);
        foot.addView(Ui.text(this,"Version "+PhoneActivity.version(this),15,20,400,R.color.muted));Ui.add(l,foot,0);
        FrameLayout f=new FrameLayout(this);f.setBackgroundColor(getColor(R.color.bg));
        FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(-2,-2,Gravity.END|Gravity.TOP);mp.topMargin=Ui.dp(this,126);mp.setMarginEnd(Ui.dp(this,54));f.addView(new LogoMarkView(this,getColor(R.color.accent_soft),255),mp);
        f.addView(l,new FrameLayout.LayoutParams(-1,-1));return f;
    }
    View preparingScreen(){
        LinearLayout l=screen();Ui.spring(l,0);Ui.add(l,Ui.text(this,"Getting ready",21,27,600,R.color.accent),0);
        movie=Ui.text(this,"",69,80,800,R.color.ink);movie.setMaxLines(2);movie.setEllipsize(android.text.TextUtils.TruncateAt.END);Ui.add(l,movie,4);
        progress=Ui.line(this);Ui.add(l,progress,26);
        LinearLayout foot=Ui.row(this);foot.addView(Ui.text(this,"Picture and sound will start together",18,24,500,R.color.muted),Ui.weight());loaded=Ui.text(this,"",18,24,500,R.color.muted);foot.addView(loaded);Ui.add(l,foot,14);return l;
    }
    View noticeScreen(){
        LinearLayout l=screen();Ui.spring(l,0);noticeTitle=Ui.text(this,"",54,63,800,R.color.ink);Ui.add(l,noticeTitle,0);
        noticeText=Ui.text(this,"",21,30,500,R.color.muted);noticeText.setMaxWidth(Ui.dp(this,645));LinearLayout.LayoutParams tp=Ui.size(-2,-2);tp.topMargin=Ui.dp(this,10);l.addView(noticeText,tp);return l;
    }
    Runnable watch=new Runnable(){public void run(){
        if(closed)return;
        if(active&&Core.now()-lastContact>3500){cancel();p.pause();p.setPlaybackSpeed(1f);notice("Waiting for your phone","The connection dropped, so the picture is paused. Check that your phone is on the same Wi-Fi and DiLu Audio is still open.");}
        if(active&&Core.now()-lastContact<=3500){
            if(p.isPlaying())started=true;
            boolean buffering=p.getPlaybackState()==Player.STATE_BUFFERING;
            if(!buffering)stalledAt=0;else if(stalledAt==0)stalledAt=Core.now();
            if(p.getPlayerError()!=null)notice("This video can\u2019t play",p.getPlayerError().getErrorCodeName());
            else if(!started)preparing();
            else if(buffering&&Core.now()-stalledAt>1000)preparing();
            else if(!buffering||showing==NOTICE)show(VIDEO);
        }
        h.postDelayed(this,250);
    }};
    void cancel(){if(scheduled!=null)h.removeCallbacks(scheduled);scheduled=null;}
    JSONObject status(){return Core.j("ok",true,"clock",Core.now(),"pos",p.getCurrentPosition(),"buffer",Core.buffer(p),"ready",p.getPlaybackState()==Player.STATE_READY,"ended",p.getPlaybackState()==Player.STATE_ENDED,"playing",p.isPlaying(),"pending",scheduled!=null||p.getPlayWhenReady(),"video",Core.videoInfo(p.getVideoFormat()),"subtitles",Core.tracks(p,C.TRACK_TYPE_TEXT),"duration",p.getDuration(),"complete",p.getBufferedPercentage()==100,"error",p.getPlayerError()==null?"":p.getPlayerError().getErrorCodeName());}
    JSONObject command(JSONObject req){
        String op=req.optString("op"),credential=req.optString("pin");
        if("pair".equals(op)){
            if(!ReceiverPair.equal(pin,credential))return Core.j("ok",false,"error","Incorrect pairing code");
            pairedToken=ReceiverPair.token();ReceiverPair.prefs(this).edit().putString("pairedToken",pairedToken).apply();
            return Core.j("ok",true,"receiverId",receiverId,"token",pairedToken);
        }
        // Keep PIN-based v0.3 compatibility while both devices update.
        if(!ReceiverPair.equal(pairedToken,credential)&&!ReceiverPair.equal(pin,credential))return Core.j("ok",false,"error","Incorrect pairing code");
        if("hello".equals(op))return Core.j("ok",true,"receiverId",receiverId);
        if(!"load".equals(op)&&!"status".equals(op)&&req.optLong("session")!=generation)return Core.j("ok",false,"error","Playback session changed");lastContact=Core.now();
        switch(op){
          case "load":
            if(!Core.valid(req.optString("url"))&&!Core.CALIBRATION.equals(req.optString("url")))return Core.j("ok",false,"error","Invalid URL");
            if(!Core.safeSubtitle(req.optString("url"),req.optString("subtitle"),req.optJSONObject("headers")))return Core.j("ok",false,"error","External subtitle must be a valid SRT/VTT URL; authenticated streams require matching origin");
            cancel();active=true;generation=req.optLong("session");
            Core.choose(p,C.TRACK_TYPE_TEXT,-2,0);Core.load(p,this,req.optString("url"),req.optString("title"),req.optJSONObject("headers"),req.optLong("pos"),req.optString("subtitle"));
            boolean test=Core.CALIBRATION.equals(req.optString("url"));goal=test?5000:Core.START_MS;started=false;stalledAt=0;movie.setText(test?"Flash and sound test":req.optString("title"));preparing();break;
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
        }catch(Exception ignored){}}}catch(Exception e){if(!closed)h.post(()->notice("DiLu Audio needs a restart","Close the app on this TV and open it again."));}
    }
    @Override protected void onDestroy(){closed=true;cancel();h.removeCallbacksAndMessages(null);try{if(server!=null)server.close();}catch(Exception ignored){}try{if(registration!=null)nsd.unregisterService(registration);}catch(Exception ignored){}p.release();super.onDestroy();}
}
