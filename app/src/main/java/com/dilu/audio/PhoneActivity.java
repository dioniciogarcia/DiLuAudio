package com.dilu.audio;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.nsd.*;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import androidx.media3.common.util.UnstableApi;
import androidx.annotation.OptIn;
import org.json.JSONObject;
import org.json.JSONArray;
import androidx.media3.common.C;
import java.util.*;

@OptIn(markerClass=UnstableApi.class)
public class PhoneActivity extends Activity {
    static final int BG=0xff111a1c, PANEL=0xff1d2a2d, MINT=0xffa7dbd0, TXT=0xffedf4f0, MUTED=0xffa5b8b6;
    EditText ip,pin,url;TextView status,position,buffer,offLabel,playLabel,videoInfo,audioInfo;Button play;SeekBar timeline,offset;Spinner profiles; Handler h=new Handler(Looper.getMainLooper());
    android.content.SharedPreferences prefs; JSONObject headers=new JSONObject();String title="Movie playback", importedUrl="", externalSubtitle="";boolean tracking,refreshing,loadingProfile; NsdManager nsd; NsdManager.DiscoveryListener discovery;
    int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);return t;}
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void add(LinearLayout l,View v,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);l.addView(v,p);}
    void weighted(LinearLayout l,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),0,dp(3),0);l.addView(v,p);}
    LinearLayout card(LinearLayout root,String heading){LinearLayout c=col();c.setPadding(dp(16),dp(16),dp(16),dp(16));c.setBackground(shape(PANEL,20));add(root,c,15);TextView t=text(heading,17,TXT);t.setTypeface(null,Typeface.BOLD);add(c,t,0);return c;}
    Button btn(String s,Runnable r,boolean primary){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(primary?BG:TXT);b.setBackground(shape(primary?MINT:0xff35464a,13));b.setMinimumHeight(dp(46));b.setOnClickListener(v->r.run());return b;}
    EditText field(String hint,String val){EditText e=new EditText(this);e.setSingleLine();e.setTextSize(15);e.setTextColor(TXT);e.setHintTextColor(MUTED);e.setHint(hint);e.setText(val);e.setPadding(dp(12),dp(12),dp(12),dp(12));e.setBackground(shape(0xff111a1c,12));return e;}
    @Override public void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("dilu",MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        LinearLayout root=col();root.setPadding(dp(18),dp(18),dp(18),dp(26));scroll.addView(root);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35)scroll.setOnApplyWindowInsetsListener((v,w)->{android.graphics.Insets i=w.getInsets(WindowInsets.Type.systemBars());scroll.setPadding(i.left,i.top,i.right,i.bottom);return w;});
        TextView logo=text("DiLu Audio",30,MINT);logo.setTypeface(null,Typeface.BOLD);add(root,logo,0);
        add(root,text("Private listening • Cinema mode",14,MUTED),3);
        LinearLayout c=card(root,"Google TV receiver");
        ip=field("Receiver IP address",prefs.getString("ip",""));ip.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);add(c,ip,12);
        pin=field("6-digit pairing code",prefs.getString("pin",""));pin.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);add(c,pin,8);
        add(c,btn("Find receiver",this::discover,false),9);
        LinearLayout stream=card(root,"Now playing");
        url=field("Paste a streaming URL","");url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);add(stream,url,11);
        add(stream,btn("Play on TV",this::start,true),10);
        status=text("Open DiLu Audio TV to get its IP and pairing code.",14,MINT);add(stream,status,12);
        timeline=new SeekBar(this);timeline.setMax(1000);add(stream,timeline,7);
        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){tracking=true;}public void onProgressChanged(SeekBar s,int v,boolean user){}public void onStopTrackingTouch(SeekBar s){tracking=false;AudioService a=AudioService.instance;if(a!=null&&a.loaded&&a.p.getDuration()>0)a.seek(a.p.getDuration()*s.getProgress()/1000);}});
        position=text("00:00 / --:--",13,MUTED);add(stream,position,0);
        LinearLayout controls=row();weighted(controls,btn("−10s",()->skip(-10000),false));play=btn("Play / Pause",()->{AudioService a=AudioService.instance;if(a!=null&&!a.url.isEmpty()){if(a.wanted)a.pause();else a.resume();}else start();},true);weighted(controls,play);weighted(controls,btn("+10s",()->skip(10000),false));add(stream,controls,8);
        add(stream,btn("Stop session",()->{AudioService a=AudioService.instance;if(a!=null)a.stopSession();},false),8);
        LinearLayout mediaCard=card(root,"Media information");
        LinearLayout info=col();info.setBackground(shape(0xff111a1c,12));info.setPadding(dp(12),dp(10),dp(12),dp(10));
        add(info,text("VIDEO · TV",11,MINT),0);videoInfo=text("Waiting for media",14,TXT);add(info,videoInfo,3);add(info,text("AUDIO · PHONE",11,MINT),8);audioInfo=text("Waiting for media",14,TXT);add(info,audioInfo,3);add(mediaCard,info,10);
        LinearLayout tracks=row();weighted(tracks,btn("Subtitles",()->trackDialog(true),false));weighted(tracks,btn("Audio tracks",()->trackDialog(false),false));add(mediaCard,tracks,9);
        LinearLayout sync=card(root,"Smart Sync");
        buffer=text("15s startup target • 180s rolling buffer",14,MUTED);add(sync,buffer,9);
        add(sync,text("Shared headphone delay",14,TXT),12);
        profiles=new Spinner(this);String[] names={"P42i + AirPods Pro 2","P42i + Beats Solo","Custom profile"};ArrayAdapter<String> ad=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names);profiles.setAdapter(ad);add(sync,profiles,5);
        offLabel=text("200 ms",25,MINT);offLabel.setGravity(Gravity.CENTER);add(sync,offLabel,13);
        offset=new SeekBar(this);offset.setMax(300);add(sync,offset,2);
        offset.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int v,boolean user){offLabel.setText((v*5-500)+" ms");}public void onStopTrackingTouch(SeekBar s){saveOffset();}});
        profiles.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> a){}public void onItemSelected(AdapterView<?> a,View v,int i,long id){prefs.edit().putInt("profile",i).apply();offset.setProgress((prefs.getInt("offset"+i,200)+500)/5);if(AudioService.instance!=null)AudioService.instance.setOffset((offset.getProgress()*5-500));}});
        profiles.setSelection(prefs.getInt("profile",0));offset.setProgress((prefs.getInt("offset"+profiles.getSelectedItemPosition(),200)+500)/5);
        LinearLayout adjustments=row();weighted(adjustments,btn("−10 ms",()->adjust(-2),false));weighted(adjustments,btn("+10 ms",()->adjust(2),false));add(sync,adjustments,6);
        add(sync,text("Set both headphones in Samsung Media output. Positive delay shifts TV later; negative shifts phone audio later. Match dialogue to the picture.",13,MUTED),12);
        add(sync,btn("Run flash / sound calibration",()->startInternal(true),false),10);
        add(sync,btn("Resync now",()->{AudioService a=AudioService.instance;if(a!=null&&a.loaded)a.resync();},false),10);
        LinearLayout updates=card(root,"DiLu Audio");add(updates,text("Version "+getVersionName(),13,MUTED),5);add(updates,btn("Check for updates",()->{AudioService a=AudioService.instance;if(a!=null&&a.wanted){new AlertDialog.Builder(this).setTitle("Stop playback first").setMessage("Stop the current session before installing an update.").setPositiveButton("OK",null).show();return;}Updater.check(this);},false),10);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},11);
        readIntent(getIntent());if(url.getText().length()==0&&AudioService.instance!=null&&!AudioService.instance.url.equals(Core.CALIBRATION)){url.setText(AudioService.instance.url);}h.post(update);
    }
    String getVersionName(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}
    void adjust(int n){offset.setProgress(Math.min(300,Math.max(0,offset.getProgress()+n)));saveOffset();}
    void saveOffset(){int n=(offset.getProgress()*5-500);prefs.edit().putInt("offset"+profiles.getSelectedItemPosition(),n).apply();if(AudioService.instance!=null)AudioService.instance.setOffset(n);}
    void skip(long n){AudioService a=AudioService.instance;if(a!=null&&a.loaded)a.seek(Math.max(0,a.p.getCurrentPosition()+n));}
    @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);readIntent(i);}
    void readIntent(Intent i){if(i==null)return;String link=i.getDataString();if(Intent.ACTION_SEND.equals(i.getAction()))link=i.getStringExtra(Intent.EXTRA_TEXT);if(link==null||!Core.valid(link))return;
        url.setText(link);importedUrl=link;externalSubtitle="";title=i.getStringExtra(Intent.EXTRA_TITLE);if(title==null)title=i.getStringExtra("title");if(title==null)title="Movie playback";headers=new JSONObject();
        try{Object raw=i.getExtras()==null?null:i.getExtras().get("headers");if(raw instanceof Bundle){Bundle b=(Bundle)raw;for(String k:b.keySet())if(b.get(k) instanceof String)headers.put(k,b.getString(k));}else if(raw instanceof String[]){String[] a=(String[])raw;for(int k=0;k+1<a.length;k+=2)headers.put(a[k],a[k+1]);}}catch(Exception ignored){}
        try{String sub=i.getStringExtra("subtitleUrl");if(sub==null)sub=i.getStringExtra("subtitle_url");if(sub!=null&&Core.safeSubtitle(link,sub,headers))externalSubtitle=sub;}catch(Exception ignored){}
        status.setText("Stream received. Tap Play on TV.");
    }
    void start(){startInternal(false);}
    void startInternal(boolean calibration){String a=ip.getText().toString().trim(),b=pin.getText().toString().trim(),u=calibration?Core.CALIBRATION:url.getText().toString().trim();
        if(a.isEmpty()||!b.matches("[0-9]{6}")||(!calibration&&!Core.valid(u))){status.setText("Enter the receiver IP, its 6-digit code and a valid HTTP(S) stream.");return;}
        prefs.edit().putString("ip",a).putString("pin",b).apply();int del=(offset.getProgress()*5-500);JSONObject hd=(!calibration&&u.equals(importedUrl))?headers:new JSONObject();String t=calibration?"Sync calibration":u.equals(importedUrl)?title:"Movie playback";
        String sub=calibration?"":externalSubtitle;if(!Core.safeSubtitle(u,sub,hd)){status.setText("Use a direct .srt or .vtt subtitle URL. With authenticated video, subtitle origin must match.");return;}
        Intent service=new Intent(this,AudioService.class);startForegroundService(service);
        status.setText("Opening audio engine…");
        h.postDelayed(new Runnable(){int attempts=0;public void run(){AudioService x=AudioService.instance;if(x!=null)x.start(a,b,u,t,hd,del,sub);else if(attempts++<20)h.postDelayed(this,100);else status.setText("Unable to start playback service.");}},100);
    }
    void externalDialog(){
        EditText e=field("https://…/subtitles.srt",externalSubtitle);
        LinearLayout content=col();content.setPadding(dp(20),dp(5),dp(20),dp(8));add(content,text("External SRT / WebVTT. Applies when you start the next playback session.",14,MUTED),5);add(content,e,10);
        new AlertDialog.Builder(this).setTitle("External subtitles").setView(content).setNegativeButton("Cancel",null).setNeutralButton("Clear",(d,w)->{externalSubtitle="";Toast.makeText(this,"External subtitle cleared for next session",Toast.LENGTH_SHORT).show();}).setPositiveButton("Save",(d,w)->{String value=e.getText().toString().trim();if(Core.safeSubtitle(url.getText().toString(),value,new JSONObject())){externalSubtitle=value;Toast.makeText(this,"Saved for next playback",Toast.LENGTH_SHORT).show();}else Toast.makeText(this,"Enter a direct SRT or VTT URL",Toast.LENGTH_LONG).show();}).show();
    }
    void trackDialog(boolean subtitles){
        AudioService a=AudioService.instance;
        JSONArray available=a!=null&&a.loaded?(subtitles?a.subtitleTracks:Core.tracks(a.p,C.TRACK_TYPE_AUDIO)):new JSONArray();
        ArrayList<String> labels=new ArrayList<>();ArrayList<int[]> picks=new ArrayList<>();int checked=-1;
        if(subtitles){labels.add("Off");picks.add(new int[]{-1,0});}
        labels.add("Automatic");picks.add(new int[]{-2,0});
        for(int i=0;i<available.length();i++){JSONObject track=available.optJSONObject(i);if(track==null)continue;
            if(!track.optBoolean("supported"))continue;
            if(track.optBoolean("selected"))checked=labels.size();
            labels.add(track.optString("label"));picks.add(new int[]{track.optInt("group"),track.optInt("track")});
        }
        if(subtitles&&checked<0)checked=0;
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(subtitles?(available.length()==0?"TV subtitles · none detected":"TV subtitles"):"Phone audio tracks");
        if(a==null||!a.loaded)builder.setMessage(subtitles?"Start playback to see available subtitle tracks. External files can be added before playback.":"Start playback to see audio tracks.");
        else builder.setSingleChoiceItems(labels.toArray(new String[0]),checked,(dialog,which)->{int[] pick=picks.get(which);if(subtitles)a.selectSubtitle(pick[0],pick[1]);else a.selectAudio(pick[0],pick[1]);dialog.dismiss();});
        if(subtitles)builder.setNeutralButton("External URL",(dialog,which)->externalDialog());
        builder.setNegativeButton("Close",null).show();
    }
    void discover(){
        if(discovery!=null)return;
        nsd=(NsdManager)getSystemService(NSD_SERVICE);status.setText("Looking for DiLu Audio TV…");
        discovery=new NsdManager.DiscoveryListener(){
          public void onDiscoveryStarted(String s){}
          public void onDiscoveryStopped(String s){}
          public void onStartDiscoveryFailed(String s,int e){runOnUiThread(()->endDiscovery("Discovery failed. Enter the TV IP manually."));}
          public void onStopDiscoveryFailed(String s,int e){}
          public void onServiceLost(NsdServiceInfo i){}
          public void onServiceFound(NsdServiceInfo i){try{nsd.resolveService(i,new NsdManager.ResolveListener(){public void onResolveFailed(NsdServiceInfo x,int e){}public void onServiceResolved(NsdServiceInfo x){runOnUiThread(()->{if(x.getHost()!=null){ip.setText(x.getHost().getHostAddress());endDiscovery("Receiver found. Enter the code shown on TV.");}});}});}catch(Exception ignored){}}
        };try{nsd.discoverServices("_dilu._tcp.",NsdManager.PROTOCOL_DNS_SD,discovery);h.postDelayed(()->{if(discovery!=null)endDiscovery("No receiver found. Enter its IP manually.");},7000);}catch(Exception e){endDiscovery("Enter the TV IP manually.");}
    }
    void endDiscovery(String m){if(discovery!=null){try{nsd.stopServiceDiscovery(discovery);}catch(Exception ignored){}discovery=null;}status.setText(m);}
    String fmt(long ms){if(ms<0)return "--:--";long s=ms/1000;return String.format(Locale.US,"%02d:%02d:%02d",s/3600,(s/60)%60,s%60);}
    Runnable update=new Runnable(){public void run(){AudioService a=AudioService.instance;if(a!=null&&!a.url.isEmpty()){status.setText(a.message);videoInfo.setText(a.videoInfo);audioInfo.setText(Core.audioInfo(a.p.getAudioFormat()));play.setText(a.wanted?"Pause":"Play");long d=a.p.getDuration(),p=a.p.getCurrentPosition();position.setText(fmt(p)+" / "+fmt(d));if(!tracking&&d>0)timeline.setProgress((int)Math.min(1000,p*1000/d));buffer.setText("Phone "+Core.buffer(a.p)/1000+"s • TV "+a.remoteBuffer/1000+"s\nRTT "+a.rtt+" ms • estimated drift "+a.drift+" ms");}h.postDelayed(this,500);}};
    @Override protected void onDestroy(){if(discovery!=null)endDiscovery("");h.removeCallbacksAndMessages(null);super.onDestroy();}
}
