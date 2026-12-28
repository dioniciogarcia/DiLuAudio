package com.dilu.audio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import java.util.ArrayDeque;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Phone interface. Playback and sync live in AudioService; this class only shows and controls them. */
@OptIn(markerClass=UnstableApi.class)
public class PhoneActivity extends Activity {
    static final int HOME=0, READY=1, PLAYING=2, DELAY=3, CONNECT=4, SETTINGS=5;
    static final int NOTHING=0, PLAY=1, TEST=2;
    static final String[] PROFILES={"P42i + AirPods Pro 2","P42i + Beats Solo","Custom"};
    static final String DEFAULT_TITLE="Movie playback";

    /** Kept in memory across light/dark or rotation changes. Links and headers are never written to storage. */
    static final class State {
        final ArrayDeque<Integer> stack=new ArrayDeque<>();
        String link="",title=DEFAULT_TITLE,importedUrl="",importedTitle=DEFAULT_TITLE,externalSubtitle="",field="";
        JSONObject headers=new JSONObject();
        int pending=NOTHING;
        State(){stack.push(HOME);}
    }

    State state;
    SharedPreferences prefs;
    NsdManager nsd;
    NsdManager.DiscoveryListener discovery;
    final Handler h=new Handler(Looper.getMainLooper());
    FrameLayout root,page,sheet;
    Runnable refresh=()->{};
    boolean dragging,launching,connecting;
    String notice="";
    int bottomInset;

    // ---------- lifecycle ----------

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("dilu",MODE_PRIVATE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root=new FrameLayout(this);page=new FrameLayout(this);root.setBackgroundColor(getColor(R.color.bg));
        root.addView(page,new FrameLayout.LayoutParams(Ui.MATCH,Ui.MATCH));setContentView(root);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,w)->{
            android.graphics.Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            page.setPadding(i.left,i.top,i.right,i.bottom);bottomInset=i.bottom;return w;});
        Object kept=getLastNonConfigurationInstance();
        if(kept instanceof State)state=(State)kept;
        else{state=new State();adoptSession();if(readIntent(getIntent())&&b==null)h.post(this::autoPlayImported);}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},11);
        render();h.post(update);
    }
    @Override public Object onRetainNonConfigurationInstance(){return state;}
    @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);if(readIntent(i)){closeSheet();home();autoPlayImported();}}
    @Override public void onBackPressed(){
        if(sheet!=null)closeSheet();
        else if(state.stack.size()>1)back();
        else super.onBackPressed();
    }
    @Override protected void onDestroy(){stopDiscovery();h.removeCallbacksAndMessages(null);super.onDestroy();}

    /** Reopening the app during a movie: take the link and title back from the running service. */
    void adoptSession(){
        AudioService a=movie();if(a==null)return;
        state.link=state.importedUrl=a.url;state.title=state.importedTitle=a.title;state.headers=a.headers;state.externalSubtitle=a.subtitle;
    }
    boolean readIntent(Intent i){
        if(i==null)return false;
        String link=Intent.ACTION_SEND.equals(i.getAction())?i.getStringExtra(Intent.EXTRA_TEXT):i.getDataString();
        if(link==null||!Core.valid(link))return false;
        String title=i.getStringExtra(Intent.EXTRA_TITLE);if(title==null)title=i.getStringExtra("title");if(title==null||title.trim().isEmpty())title=DEFAULT_TITLE;
        state.link=state.importedUrl=link;state.title=state.importedTitle=title;state.externalSubtitle="";state.field="";state.headers=new JSONObject();
        try{
            Object raw=i.getExtras()==null?null:i.getExtras().get("headers");
            if(raw instanceof Bundle){Bundle b=(Bundle)raw;for(String k:b.keySet())if(b.get(k) instanceof String)state.headers.put(k,b.getString(k));}
            else if(raw instanceof String[]){String[] a=(String[])raw;for(int k=0;k+1<a.length;k+=2)state.headers.put(a[k],a[k+1]);}
        }catch(Exception ignored){}
        try{
            String sub=i.getStringExtra("subtitleUrl");if(sub==null)sub=i.getStringExtra("subtitle_url");
            if(sub!=null&&Core.safeSubtitle(link,sub,state.headers))state.externalSubtitle=sub;
        }catch(Exception ignored){}
        return true;
    }

    // ---------- session helpers ----------

    static AudioService session(){AudioService a=AudioService.instance;return a!=null&&!a.url.isEmpty()?a:null;}
    static boolean isTest(AudioService a){return a!=null&&Core.CALIBRATION.equals(a.url);}
    static AudioService movie(){AudioService a=session();return isTest(a)?null:a;}
    String address(){return prefs.getString("ip","");}
    boolean paired(){return !address().isEmpty()&&ReceiverPair.valid(prefs.getString("receiverToken",""))&&!prefs.getString("receiverId","").isEmpty();}
    void autoPlayImported(){if(paired()&&!launching&&(movie()==null||!movie().url.equals(state.link)))play(false);}
    int profile(){return Math.max(0,Math.min(PROFILES.length-1,prefs.getInt("profile",0)));}
    int offset(int i){return prefs.getInt("offset"+i,200);}
    static String ms(int n){return (n<0?"\u2212":"")+Math.abs(n)+" ms";}
    static String host(String link){String x=Uri.parse(link).getHost();return x==null?"":x;}
    static String time(long ms){
        if(ms<0)return "--:--";long s=ms/1000;
        return s>=3600?String.format(Locale.US,"%d:%02d:%02d",s/3600,s/60%60,s%60):String.format(Locale.US,"%02d:%02d",s/60,s%60);
    }

    void play(boolean test){
        if(launching)return;
        if(!paired()){state.pending=test?TEST:PLAY;go(CONNECT);return;}
        String url=test?Core.CALIBRATION:state.link;
        if(!test&&!Core.valid(url))return;
        JSONObject hd=!test&&url.equals(state.importedUrl)?state.headers:new JSONObject();
        String sub=test?"":state.externalSubtitle,name=test?"Sync calibration":state.title;
        if(!Core.safeSubtitle(url,sub,hd)){Toast.makeText(this,"That subtitle link can\u2019t be used with this video",Toast.LENGTH_LONG).show();return;}
        String ip=address(),pin=prefs.getString("receiverToken","");int delay=offset(profile());
        launching=true;startForegroundService(new Intent(this,AudioService.class));
        if(!test)go(READY);
        h.postDelayed(new Runnable(){int attempts=0;public void run(){
            AudioService a=AudioService.instance;
            if(a!=null){a.start(ip,pin,url,name,hd,delay,sub);launching=false;refresh.run();}
            else if(attempts++<20)h.postDelayed(this,100);
            else{launching=false;Toast.makeText(PhoneActivity.this,"Playback couldn\u2019t start. Try again.",Toast.LENGTH_LONG).show();refresh.run();}
        }},100);
    }
    void stop(){AudioService a=AudioService.instance;if(a!=null)a.stopSession();}

    final Runnable update=new Runnable(){public void run(){
        AudioService a=session();
        if(a!=null&&a.lost&&a.message.contains("Incorrect pairing code")&&screen()!=CONNECT){
            // The TV makes a new code each time its app starts.
            state.pending=isTest(a)?TEST:PLAY;a.stopSession();closeSheet();prefs.edit().remove("receiverToken").remove("receiverId").apply();notice="Pair your TV again using the code on its screen.";
            if(screen()==READY||screen()==PLAYING)state.stack.pop();
            go(CONNECT);
        }else if(isTest(a)&&"Finished".equals(a.display()))a.stopSession();
        refresh.run();h.postDelayed(this,500);
    }};

    // ---------- navigation ----------

    int screen(){return state.stack.peek();}
    void go(int s){if(s==HOME){home();return;}if(screen()!=s)state.stack.push(s);render();}
    void replace(int s){state.stack.pop();if(state.stack.isEmpty()||state.stack.peek()!=s)state.stack.push(s);render();}
    void back(){if(screen()==CONNECT)state.pending=NOTHING;if(state.stack.size()>1)state.stack.pop();render();}
    void home(){state.stack.clear();state.stack.push(HOME);render();}

    void render(){
        stopDiscovery();dragging=false;refresh=()->{};
        View focus=getCurrentFocus();if(focus!=null)((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(),0);
        page.removeAllViews();
        switch(screen()){
            case READY:buildReady();break;case PLAYING:buildPlaying();break;case DELAY:buildDelay();break;
            case CONNECT:buildConnect();break;case SETTINGS:buildSettings();break;default:buildHome();
        }
        refresh.run();
    }
    /** Scrolls when needed; otherwise fills the screen so bottom buttons sit at the bottom. */
    LinearLayout page(int side,String name){
        ScrollView s=new ScrollView(this);s.setFillViewport(true);s.setVerticalScrollBarEnabled(false);
        LinearLayout l=Ui.col(this);l.setPadding(Ui.dp(this,side),Ui.dp(this,12),Ui.dp(this,side),Ui.dp(this,20));
        s.addView(l,new FrameLayout.LayoutParams(Ui.MATCH,Ui.WRAP));page.addView(s,new FrameLayout.LayoutParams(Ui.MATCH,Ui.MATCH));
        if(Build.VERSION.SDK_INT>=28)s.setAccessibilityPaneTitle(name);
        return l;
    }
    /** Small round buttons carry 2dp of invisible touch area; pull them out so circles line up with the margin. */
    View top(View button,boolean right){LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)button.getLayoutParams();if(right)p.setMarginEnd(-Ui.dp(this,2));else p.setMarginStart(-Ui.dp(this,2));button.setLayoutParams(p);return button;}

    boolean shortScreen(){return getResources().getConfiguration().screenHeightDp<720;}
    boolean largeText(){return getResources().getConfiguration().fontScale>1.3f;}

    // ---------- home ----------

    void buildHome(){
        LinearLayout l=page(20,"Home");
        LinearLayout head=Ui.row(this);head.addView(Ui.heading(this,"DiLu Audio",34,44,800),Ui.weight());
        head.addView(top(Ui.roundButton(this,R.drawable.ic_gear,"Settings",()->go(SETTINGS)),true));Ui.add(l,head,0);

        LinearLayout card=Ui.col(this);card.setBackground(Ui.card(this,28));card.setPadding(Ui.dp(this,20),Ui.dp(this,24),Ui.dp(this,20),Ui.dp(this,20));Ui.add(l,card,22);
        LinearLayout info=Ui.row(this);info.setGravity(Gravity.TOP);Ui.add(card,info,0);
        LinearLayout words=Ui.col(this);info.addView(words,Ui.weight());Ui.gap(info,16);info.addView(new LogoMarkView(this,getColor(R.color.accent),84));
        TextView kicker=Ui.text(this,"",15,20,600,R.color.accent),title=Ui.heading(this,"",32,38,800),detail=Ui.text(this,"",15,22,400,R.color.muted);
        title.setMaxLines(3);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.add(words,kicker,0);Ui.add(words,title,6);Ui.add(words,detail,4);
        LinearLayout playButton=Ui.button(this,"Play on TV",R.drawable.ic_play,true,60,()->play(false));Ui.add(card,playButton,26);
        LinearLayout openButton=Ui.button(this,"Open player",0,true,60,()->{AudioService a=movie();if(a!=null)go(a.everPlayed?PLAYING:READY);});Ui.add(card,openButton,26);

        LinearLayout box=Ui.row(this);box.setBackground(Ui.card(this,28));box.setPadding(Ui.dp(this,20),0,Ui.dp(this,20),0);Ui.add(l,box,12);
        box.addView(Ui.icon(this,R.drawable.ic_link,22,getColor(R.color.muted)));Ui.gap(box,12);
        EditText link=field("",16,500);link.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);link.setImeOptions(EditorInfo.IME_ACTION_DONE);link.setMinimumHeight(Ui.dp(this,56));link.setText(state.field);link.setSaveEnabled(false);
        box.addView(link,Ui.weight());
        TextView error=Ui.text(this,"That isn\u2019t a video link. It should start with http:// or https://",14,20,500,R.color.ink);error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);error.setVisibility(View.GONE);Ui.add(l,error,8);
        link.addTextChangedListener(new Changed(){void changed(String s){
            state.field=s;String x=s.trim();Ui.show(error,false);
            if(Core.valid(x)&&!x.equals(state.link)){state.link=x;state.title=x.equals(state.importedUrl)?state.importedTitle:DEFAULT_TITLE;refresh.run();}
        }});
        Runnable validate=()->Ui.show(error,!link.getText().toString().trim().isEmpty()&&!Core.valid(link.getText().toString().trim()));
        link.setOnEditorActionListener((v,id,e)->{validate.run();return false;});
        link.setOnFocusChangeListener((v,on)->{if(!on)validate.run();});

        Ui.add(l,Ui.heading(this,"Your setup",20,26,700),32);
        TextView tvDetail=setupRow(l,R.drawable.ic_tv,"DiLu Audio TV",()->go(CONNECT));
        Ui.addDivider(l,66);
        TextView delayDetail=setupRow(l,R.drawable.ic_phones,PROFILES[profile()],()->go(DELAY));

        refresh=()->{
            AudioService a=movie();boolean running=a!=null&&(state.link.isEmpty()||a.url.equals(state.link)),has=Core.valid(state.link);
            Ui.setText(kicker,running?(a.wanted?"Now playing":"Paused"):"Ready to play");Ui.show(kicker,running||has);
            Ui.setText(title,running?a.title:has?state.title:"Nothing to play yet");
            Ui.setText(detail,running?host(a.url):has?host(state.link):"Open a video in BruniO or Nuvio and choose DiLu Audio, or paste a link below.");
            Ui.show(openButton,running);Ui.show(playButton,!running&&has);
            link.setHint(has||running?"Paste another video link":"Paste a video link");
            Ui.setText(tvDetail,paired()?"Saved receiver · connects automatically":"Not connected");
            Ui.setText(delayDetail,"Play the sound, "+ms(offset(profile()))+" delay");
        };
    }
    TextView setupRow(LinearLayout l,int icon,String name,Runnable r){
        LinearLayout row=Ui.row(this);row.setMinimumHeight(Ui.dp(this,84));row.setPadding(0,Ui.dp(this,8),0,Ui.dp(this,8));row.setBackground(Ui.pressable(this,0,Ui.dp(this,22)));
        row.addView(Ui.circle(this,icon,52,24,getColor(R.color.accent_soft),getColor(R.color.accent)));Ui.gap(row,14);
        LinearLayout words=Ui.col(this);TextView detail=Ui.text(this,"",14,20,400,R.color.muted);
        Ui.add(words,Ui.text(this,name,17,24,600,R.color.ink),0);Ui.add(words,detail,0);row.addView(words,Ui.weight());
        Ui.gap(row,10);row.addView(Ui.icon(this,R.drawable.ic_right,20,getColor(R.color.muted)));Ui.click(row,r);Ui.add(l,row,0);return detail;
    }
    EditText field(String hint,int size,int weight){
        EditText e=new EditText(this);e.setBackground(null);e.setPadding(0,0,0,0);e.setSingleLine();e.setTextSize(size);e.setTypeface(Ui.font(this,weight));
        e.setTextColor(getColor(R.color.ink));e.setHintTextColor(getColor(R.color.muted));e.setHint(hint);return e;
    }
    abstract static class Changed implements TextWatcher {
        abstract void changed(String s);
        public void beforeTextChanged(CharSequence s,int a,int b,int c){}
        public void onTextChanged(CharSequence s,int a,int b,int c){}
        public void afterTextChanged(Editable e){changed(e.toString());}
    }

    // ---------- getting ready ----------

    void buildReady(){
        LinearLayout l=page(24,"Getting ready");
        Ui.addWrapped(l,Ui.roundButton(this,R.drawable.ic_down,"Go to Home",this::home),0);
        Ui.spring(l,20);LogoMarkView mark=new LogoMarkView(this,getColor(R.color.track),shortScreen()?120:176);LinearLayout.LayoutParams mp=Ui.size(Ui.WRAP,Ui.WRAP);mp.gravity=Gravity.CENTER_HORIZONTAL;l.addView(mark,mp);Ui.spring(l,24);
        TextView title=Ui.heading(this,"Getting ready",38,46,800),body=Ui.text(this,"",16,24,500,R.color.muted);title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Ui.add(l,title,0);Ui.add(l,body,6);
        LinearLayout bars=Ui.col(this);Ui.add(l,bars,34);
        Loading phone=new Loading(bars,R.drawable.ic_phones,"Phone sound",0),tv=new Loading(bars,R.drawable.ic_tv,"TV picture",26);
        Ui.spring(l,32);
        Ui.add(l,Ui.button(this,"Cancel",0,false,60,()->{stop();home();}),0);
        refresh=()->{
            AudioService a=movie();
            if(a==null){if(!launching)home();return;}
            if(a.everPlayed&&a.playing&&!a.starting){replace(PLAYING);return;}
            boolean error=a.message.startsWith("Playback error");
            Ui.setText(title,a.lost?"Can\u2019t reach your TV":error?"Can\u2019t play this video":"Getting ready");
            Ui.setText(body,a.lost?"Open DiLu Audio on the TV and check that both are on the same Wi-Fi. This keeps trying.":error?a.message:a.title+" starts on both at the same moment, once each has "+a.target/1000+" seconds loaded.");
            Ui.show(bars,!a.lost&&!error);
            phone.set(a.loaded?Core.buffer(a.p):0,a.target,a.p.getBufferedPercentage()==100);tv.set(a.remoteBuffer,a.target,false);
        };
    }
    final class Loading {
        final TextView value;final Ui.ProgressLine line;
        Loading(LinearLayout l,int icon,String name,int gap){
            LinearLayout row=Ui.row(PhoneActivity.this);row.addView(Ui.icon(PhoneActivity.this,icon,24,getColor(R.color.accent)));Ui.gap(row,12);
            row.addView(Ui.text(PhoneActivity.this,name,17,24,600,R.color.ink),Ui.weight());value=Ui.text(PhoneActivity.this,"",17,24,600,R.color.muted);row.addView(value);
            line=Ui.line(PhoneActivity.this);Ui.add(l,row,gap);Ui.add(l,line,12);
        }
        void set(long done,long goal,boolean complete){
            boolean ready=complete||done>=goal;Ui.setText(value,ready?"Ready":done/1000+" of "+goal/1000+" s");
            value.setTextColor(getColor(ready?R.color.accent:R.color.muted));line.set(ready?1:done,ready?1:goal);
        }
    }

    // ---------- now playing ----------

    void buildPlaying(){
        LinearLayout l=page(24,"Now playing");
        LinearLayout head=Ui.row(this);head.addView(top(Ui.roundButton(this,R.drawable.ic_down,"Go to Home",this::home),false));
        FrameLayout middle=new FrameLayout(this);head.addView(middle,Ui.weight());
        LinearLayout pill=Ui.row(this);pill.setMinimumHeight(Ui.dp(this,36));pill.setPadding(Ui.dp(this,14),Ui.dp(this,6),Ui.dp(this,14),Ui.dp(this,6));
        ImageView check=Ui.icon(this,R.drawable.ic_check,18,getColor(R.color.accent));LinearLayout.LayoutParams cp=(LinearLayout.LayoutParams)check.getLayoutParams();cp.setMarginEnd(Ui.dp(this,6));pill.addView(check);
        TextView status=Ui.text(this,"",14,20,700,R.color.muted);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);pill.addView(status);
        middle.addView(pill,new FrameLayout.LayoutParams(Ui.WRAP,Ui.WRAP,Gravity.CENTER));
        head.addView(top(Ui.roundButton(this,R.drawable.ic_info,"Playback details",()->go(SETTINGS)),true));Ui.add(l,head,0);

        Ui.spring(l,16);LogoMarkView mark=new LogoMarkView(this,getColor(R.color.accent),shortScreen()?124:216);LinearLayout.LayoutParams mp=Ui.size(Ui.WRAP,Ui.WRAP);mp.gravity=Gravity.CENTER_HORIZONTAL;l.addView(mark,mp);Ui.spring(l,16);

        TextView title=Ui.heading(this,"",38,46,800),detail=Ui.text(this,"",16,24,500,R.color.muted);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.add(l,title,0);Ui.add(l,detail,4);
        SeekBar bar=Ui.slider(this,1000,"Position");Ui.add(l,bar,8);
        LinearLayout times=Ui.row(this);TextView now=Ui.text(this,"",14,20,600,R.color.muted),total=Ui.text(this,"",14,20,600,R.color.muted);times.addView(now,Ui.weight());times.addView(total);Ui.add(l,times,0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){dragging=true;}
            public void onProgressChanged(SeekBar s,int v,boolean user){
                AudioService a=movie();if(!user||a==null||a.p.getDuration()<=0)return;long at=a.p.getDuration()*v/1000;Ui.setText(now,time(at));
                if(!dragging&&a.loaded)a.seek(at); // keyboard and TalkBack changes have no release event
            }
            public void onStopTrackingTouch(SeekBar s){dragging=false;AudioService a=movie();if(a!=null&&a.loaded&&a.p.getDuration()>0)a.seek(a.p.getDuration()*s.getProgress()/1000);}
        });

        Ui.spring(l,16);
        LinearLayout controls=Ui.row(this);controls.setGravity(Gravity.CENTER);controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        controls.addView(skipButton("\u221210","Back 10 seconds",-10000));Ui.gap(controls,26);
        ImageView toggle=Ui.circle(this,R.drawable.ic_pause,96,40,getColor(R.color.primary),getColor(R.color.on_primary));toggle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);Ui.click(toggle,this::toggle);controls.addView(toggle);
        Ui.gap(controls,26);controls.addView(skipButton("+10","Forward 10 seconds",10000));Ui.add(l,controls,0);
        Ui.spring(l,20);

        View[] actions={action(R.drawable.ic_subs,"Subtitles",()->trackSheet(true),false),action(R.drawable.ic_audio,"Language",()->trackSheet(false),false),action(R.drawable.ic_delay,"Delay",()->go(DELAY),false),action(R.drawable.ic_stop,"Stop",()->{stop();home();},true)};
        int columns=largeText()?2:4;LinearLayout line=null;
        for(int i=0;i<actions.length;i++){if(i%columns==0){line=Ui.row(this);line.setGravity(Gravity.TOP);Ui.add(l,line,i==0?0:14);}line.addView(actions[i],Ui.weight());}

        refresh=()->{
            AudioService a=movie();
            if(a==null){if(!launching)home();return;}
            String s=a.display();boolean sync=s.equals("In sync"),error=a.message.startsWith("Playback error");
            Ui.setText(status,s);Ui.show(check,sync);status.setTextColor(getColor(sync?R.color.accent:a.lost||error?R.color.ink:R.color.muted));
            if(!s.equals(pill.getTag())){pill.setTag(s);pill.setBackground(Ui.shape(getColor(sync?R.color.accent_soft:R.color.button),Ui.dp(this,18)));}
            mark.setAnimated(a.p.isPlaying());
            Ui.setText(title,a.title);Ui.setText(detail,error?a.message:"Picture on the TV, sound in both headphones");
            boolean pause=a.wanted;if(!Boolean.valueOf(pause).equals(toggle.getTag())){toggle.setTag(pause);toggle.setImageResource(pause?R.drawable.ic_pause:R.drawable.ic_play);toggle.setContentDescription(pause?"Pause":"Play");}
            long d=a.p.getDuration(),at=Math.max(0,a.p.getCurrentPosition());Ui.enable(bar,d>0&&a.loaded);Ui.setText(total,time(d));
            if(!dragging){Ui.setText(now,time(at));bar.setProgress(d>0?(int)Math.min(1000,at*1000/d):0);}
            if(Build.VERSION.SDK_INT>=30)bar.setStateDescription(time(at)+" of "+time(d));
        };
    }
    void toggle(){
        AudioService a=movie();if(a==null)return;
        if(a.wanted)a.pause();
        else if(a.message.startsWith("Playback error")){a.start(a.host,a.pin,a.url,a.title,a.headers,a.offset,a.subtitle);replace(READY);return;}
        else{if("Finished".equals(a.display()))a.seek(0);a.resume();}
        refresh.run();
    }
    void skip(long n){AudioService a=movie();if(a==null||!a.loaded)return;long d=a.p.getDuration(),to=Math.max(0,a.p.getCurrentPosition()+n);a.seek(d>0?Math.min(to,Math.max(0,d-1000)):to);refresh.run();}
    View skipButton(String s,String label,long n){
        TextView t=Ui.text(this,s,17,24,700,R.color.ink);t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,17);t.setGravity(Gravity.CENTER);t.setContentDescription(label);
        t.setBackground(Ui.pressable(this,getColor(R.color.button),Ui.dp(this,34)));t.setLayoutParams(Ui.size(Ui.dp(this,68),Ui.dp(this,68)));Ui.click(t,()->skip(n));return t;
    }
    View action(int icon,String name,Runnable r,boolean danger){
        LinearLayout c=Ui.col(this);c.setGravity(Gravity.CENTER_HORIZONTAL);c.addView(Ui.circle(this,icon,60,25,getColor(danger?R.color.stop:R.color.button),danger?0xffffffff:getColor(R.color.ink)));
        TextView t=Ui.text(this,name,13,18,600,R.color.ink);t.setGravity(Gravity.CENTER);Ui.add(c,t,8);Ui.click(c,r);return c;
    }

    // ---------- match the voices ----------

    void buildDelay(){
        LinearLayout l=page(20,"Match the voices");
        LinearLayout head=Ui.row(this);head.addView(top(Ui.roundButton(this,R.drawable.ic_back,"Back",this::back),false));Ui.gap(head,14);head.addView(Ui.heading(this,"Match the voices",28,36,800),Ui.weight());Ui.add(l,head,0);
        LinearLayout card=Ui.col(this);card.setBackground(Ui.card(this,28));card.setPadding(Ui.dp(this,16),Ui.dp(this,20),Ui.dp(this,16),Ui.dp(this,16));Ui.add(l,card,20);
        TextView value=Ui.text(this,"",60,66,800,R.color.ink),hint=Ui.text(this,"",15,22,500,R.color.muted);value.setGravity(Gravity.CENTER);hint.setGravity(Gravity.CENTER);Ui.add(card,value,0);Ui.add(card,hint,2);
        SeekBar bar=Ui.slider(this,300,"Delay");Ui.add(card,bar,6);
        TextView[] numbers=new TextView[PROFILES.length];
        Runnable draw=()->{
            int n=bar.getProgress()*5-500;android.text.SpannableString s=new android.text.SpannableString(ms(n));int cut=s.length()-3;
            s.setSpan(new android.text.style.RelativeSizeSpan(.4f),cut,s.length(),0);s.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.muted)),cut,s.length(),0);value.setText(s);
            Ui.setText(hint,n>0?"The picture waits for your headphones":n<0?"The sound waits for the picture":"Picture and sound start together");
            if(Build.VERSION.SDK_INT>=30)bar.setStateDescription(n+" milliseconds");
            if(numbers[profile()]!=null)Ui.setText(numbers[profile()],ms(n));
        };
        Runnable save=()->{int n=bar.getProgress()*5-500;prefs.edit().putInt("offset"+profile(),n).apply();if(AudioService.instance!=null)AudioService.instance.setOffset(n);};
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            boolean held;public void onStartTrackingTouch(SeekBar s){held=true;}
            public void onProgressChanged(SeekBar s,int v,boolean user){draw.run();if(user&&!held)save.run();}
            public void onStopTrackingTouch(SeekBar s){held=false;save.run();}
        });
        LinearLayout buttons=Ui.row(this);buttons.addView(nudge("Voice comes first","\u221210 ms",()->{bar.setProgress(Math.max(0,bar.getProgress()-2));save.run();}),Ui.weight());
        buttons.addView(nudge("Lips move first","+10 ms",()->{bar.setProgress(Math.min(300,bar.getProgress()+2));save.run();}),Ui.weight());Ui.add(card,buttons,6);
        for(int i=0;i<2;i++){LinearLayout.LayoutParams np=(LinearLayout.LayoutParams)buttons.getChildAt(i).getLayoutParams();np.height=Ui.MATCH;if(i==1)np.setMarginStart(Ui.dp(this,10));} // same height when one label wraps

        Ui.add(l,Ui.heading(this,"Headphones",20,26,700),24);
        ImageView[] checks=new ImageView[PROFILES.length];View[] rows=new View[PROFILES.length];
        Runnable select=()->{for(int i=0;i<PROFILES.length;i++){boolean on=i==profile();checks[i].setVisibility(on?View.VISIBLE:View.INVISIBLE);rows[i].setSelected(on);Ui.setText(numbers[i],ms(offset(i)));}};
        for(int i=0;i<PROFILES.length;i++){
            int k=i;LinearLayout row=Ui.row(this);row.setMinimumHeight(Ui.dp(this,58));row.addView(Ui.text(this,PROFILES[i],17,24,600,R.color.ink),Ui.weight());Ui.gap(row,12);
            numbers[i]=Ui.text(this,"",15,22,500,R.color.muted);row.addView(numbers[i]);Ui.gap(row,12);checks[i]=Ui.icon(this,R.drawable.ic_check,24,getColor(R.color.accent));row.addView(checks[i]);rows[i]=row;
            Ui.click(row,()->{prefs.edit().putInt("profile",k).apply();select.run();bar.setProgress((offset(k)+500)/5);draw.run();if(AudioService.instance!=null)AudioService.instance.setOffset(offset(k));});
            Ui.add(l,row,0);if(i<PROFILES.length-1)Ui.addDivider(l,0);
        }
        Ui.spring(l,24);
        TextView testing=Ui.text(this,"",14,20,500,R.color.muted);testing.setGravity(Gravity.CENTER);testing.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);Ui.add(l,testing,0);
        LinearLayout test=Ui.button(this,"Run flash and sound test",R.drawable.ic_flash,true,56,this::toggleTest);Ui.add(l,test,10);
        LinearLayout resync=Ui.button(this,"Resync now",R.drawable.ic_sync,false,52,()->{AudioService a=session();if(a!=null&&a.loaded)a.resync();});Ui.add(l,resync,10);
        select.run();bar.setProgress((offset(profile())+500)/5);draw.run();
        refresh=()->{
            AudioService a=session();boolean on=isTest(a)||(launching&&a==null);Ui.setText(Ui.label(test),on?"Stop test":"Run flash and sound test");
            Ui.show(testing,on);if(on)Ui.setText(testing,a==null?"Getting ready":a.playing?"Adjust until the flash and the tone match":a.lost?"TV not responding":a.display());
            Ui.enable(resync,a!=null&&a.loaded&&a.wanted);
        };
    }
    void toggleTest(){
        if(isTest(session())){stop();refresh.run();return;}
        AudioService a=movie();
        if(a==null){play(true);refresh.run();return;}
        new AlertDialog.Builder(this).setMessage("This stops "+a.title+".").setNegativeButton("Cancel",null).setPositiveButton("Run test",(d,w)->play(true)).show();
    }
    View nudge(String name,String amount,Runnable r){
        LinearLayout c=Ui.col(this);c.setGravity(Gravity.CENTER);c.setMinimumHeight(Ui.dp(this,76));c.setPadding(Ui.dp(this,8),Ui.dp(this,10),Ui.dp(this,8),Ui.dp(this,10));c.setBackground(Ui.pressable(this,getColor(R.color.button),Ui.dp(this,22)));
        TextView a=Ui.text(this,name,15,22,700,R.color.ink),b=Ui.text(this,amount,15,22,600,R.color.accent);a.setGravity(Gravity.CENTER);b.setGravity(Gravity.CENTER);Ui.add(c,a,0);Ui.add(c,b,0);Ui.click(c,r);return c;
    }

    // ---------- sheets ----------

    void trackSheet(boolean subtitles){
        AudioService a=movie();if(a==null)return;
        LinearLayout l=openSheet(subtitles?"Subtitles on TV":"Language");
        JSONArray tracks=!a.loaded?new JSONArray():subtitles?a.subtitleTracks:Core.tracks(a.p,C.TRACK_TYPE_AUDIO);
        int group=subtitles?a.subtitleGroup:a.audioGroup,track=subtitles?a.subtitleTrack:a.audioTrack,count=0;
        LinearLayout list=Ui.col(this);Ui.add(l,list,10);
        if(subtitles)trackRow(list,"Off","",group==-1,()->a.selectSubtitle(-1,0));
        trackRow(list,"Automatic","",group==-2,()->{if(subtitles)a.selectSubtitle(-2,0);else a.selectAudio(-2,0);});
        for(int i=0;i<tracks.length();i++){
            JSONObject t=tracks.optJSONObject(i);if(t==null||!t.optBoolean("supported"))continue;count++;
            int g=t.optInt("group"),n=t.optInt("track");String label=t.optString("label"),name=t.optString("language"),detail="";
            if(name.isEmpty())name=label;
            else{detail=label;if(detail.startsWith(name+" · "))detail=detail.substring(name.length()+3);if(detail.endsWith(" · "+name))detail=detail.substring(0,detail.length()-name.length()-3);}
            trackRow(list,name,detail,group==g&&track==n,()->{if(subtitles)a.selectSubtitle(g,n);else a.selectAudio(g,n);});
        }
        String empty=!a.loaded?"Choices appear once the video loads.":subtitles&&count==0?"This video has no subtitles.":!subtitles&&count<2?"This video has one language.":"";
        if(!empty.isEmpty())Ui.add(l,Ui.text(this,empty,14,20,400,R.color.muted),14);
        if(subtitles)Ui.add(l,Ui.button(this,"Add an SRT or VTT link",R.drawable.ic_plus,false,56,this::externalDialog),20);
    }
    void trackRow(LinearLayout list,String name,String detail,boolean on,Runnable pick){
        LinearLayout row=Ui.row(this);row.setMinimumHeight(Ui.dp(this,60));row.setPadding(0,Ui.dp(this,8),0,Ui.dp(this,8));row.setSelected(on);
        LinearLayout words=Ui.col(this);Ui.add(words,Ui.text(this,name,18,24,600,R.color.ink),0);if(!detail.isEmpty())Ui.add(words,Ui.text(this,detail,14,20,400,R.color.muted),0);row.addView(words,Ui.weight());
        if(on)row.addView(Ui.icon(this,R.drawable.ic_check,24,getColor(R.color.accent)));
        Ui.click(row,()->{pick.run();closeSheet();});Ui.add(list,row,0);Ui.addDivider(list,0);
    }
    LinearLayout openSheet(String name){
        closeSheet();sheet=new FrameLayout(this);sheet.setBackgroundColor(0x9e000000);sheet.setOnClickListener(v->closeSheet());sheet.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int limit=getResources().getDisplayMetrics().heightPixels*8/10;
        ScrollView s=new ScrollView(this){@Override protected void onMeasure(int w,int height){super.onMeasure(w,MeasureSpec.makeMeasureSpec(Math.min(limit,MeasureSpec.getSize(height)),MeasureSpec.AT_MOST));}};
        float r=Ui.dp(this,32);android.graphics.drawable.GradientDrawable bg=Ui.shape(getColor(R.color.surface),0);bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});s.setBackground(bg);s.setClipToOutline(true);s.setClickable(true);
        LinearLayout l=Ui.col(this);l.setPadding(Ui.dp(this,20),Ui.dp(this,24),Ui.dp(this,20),Ui.dp(this,20)+bottomInset);s.addView(l);
        LinearLayout head=Ui.row(this);head.addView(Ui.heading(this,name,26,34,800),Ui.weight());head.addView(Ui.button(this,"Done",0,false,48,this::closeSheet),Ui.size(Ui.WRAP,Ui.WRAP));Ui.add(l,head,0);
        if(Build.VERSION.SDK_INT>=28)s.setAccessibilityPaneTitle(name);
        sheet.addView(s,new FrameLayout.LayoutParams(Ui.MATCH,Ui.WRAP,Gravity.BOTTOM));root.addView(sheet,new FrameLayout.LayoutParams(Ui.MATCH,Ui.MATCH));
        page.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);return l;
    }
    void closeSheet(){if(sheet==null)return;root.removeView(sheet);sheet=null;page.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);}

    void externalDialog(){
        EditText e=field("https://\u2026/subtitles.srt",16,500);e.setText(state.externalSubtitle);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        e.setBackground(Ui.shape(getColor(R.color.button),Ui.dp(this,16)));e.setPadding(Ui.dp(this,16),Ui.dp(this,14),Ui.dp(this,16),Ui.dp(this,14));
        LinearLayout c=Ui.col(this);c.setPadding(Ui.dp(this,24),Ui.dp(this,8),Ui.dp(this,24),Ui.dp(this,8));Ui.add(c,Ui.text(this,"Applies the next time you start the video.",14,20,400,R.color.muted),0);Ui.add(c,e,12);
        new AlertDialog.Builder(this).setTitle("Subtitle link").setView(c).setNegativeButton("Cancel",null)
            .setNeutralButton("Clear",(d,w)->{state.externalSubtitle="";Toast.makeText(this,"Subtitle link cleared",Toast.LENGTH_SHORT).show();})
            .setPositiveButton("Save",(d,w)->{
                String v=e.getText().toString().trim();JSONObject hd=state.link.equals(state.importedUrl)?state.headers:new JSONObject();
                if(Core.safeSubtitle(state.link,v,hd)){state.externalSubtitle=v;Toast.makeText(this,"Saved for the next start",Toast.LENGTH_SHORT).show();}
                else Toast.makeText(this,hd.length()>0?"Use an SRT or VTT link from the same site as the video":"Enter a direct SRT or VTT link",Toast.LENGTH_LONG).show();
            }).show();
    }

    // ---------- connect ----------

    static final int SEARCHING=0, FOUND=1, MISSING=2, TYPING=3;
    int search;String found="";Runnable searchTimeout;

    void buildConnect(){
        LinearLayout l=page(20,"Connect your TV");
        Ui.addWrapped(l,top(Ui.roundButton(this,R.drawable.ic_back,"Back",this::back),false),0);
        Ui.add(l,Ui.heading(this,"Connect your TV",34,42,800),18);
        Ui.add(l,Ui.text(this,"Open DiLu Audio on your Google TV and leave it on screen.",16,24,500,R.color.muted),6);
        LinearLayout card=Ui.row(this);card.setBackground(Ui.card(this,22));card.setPadding(Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,16));card.setMinimumHeight(Ui.dp(this,84));Ui.add(l,card,26);
        card.addView(Ui.circle(this,R.drawable.ic_tv,52,24,getColor(R.color.accent_soft),getColor(R.color.accent)));Ui.gap(card,14);
        LinearLayout words=Ui.col(this);card.addView(words,Ui.weight());
        TextView name=Ui.text(this,"",17,24,600,R.color.ink),detail=Ui.text(this,"",14,20,400,R.color.muted);name.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);Ui.add(words,name,0);Ui.add(words,detail,0);
        EditText ip=field("IP address, like 192.168.1.42",17,600);ip.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);ip.setMinimumHeight(Ui.dp(this,52));ip.setText(address());ip.setSaveEnabled(false);Ui.add(words,ip,0);
        ProgressBar spin=new ProgressBar(this);card.addView(spin,Ui.size(Ui.dp(this,24),Ui.dp(this,24)));
        ImageView ok=Ui.icon(this,R.drawable.ic_check,24,getColor(R.color.accent));card.addView(ok);
        LinearLayout links=largeText()?Ui.col(this):Ui.row(this);Ui.add(l,links,4);
        View again=textButton("Search again",()->{hideError();search();}),type=textButton("Type the IP address",()->{stopDiscovery();search=TYPING;refresh.run();ip.requestFocus();((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(ip,0);});
        links.addView(again,Ui.size(Ui.WRAP,Ui.WRAP));if(!largeText())links.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));links.addView(type,Ui.size(Ui.WRAP,Ui.WRAP));

        TextView codeTitle=Ui.heading(this,"Code on the TV screen",20,26,700);Ui.add(l,codeTitle,22);
        EditText code=field("",42,700);code.setId(View.generateViewId());codeTitle.setLabelFor(code.getId());code.setInputType(InputType.TYPE_CLASS_NUMBER);code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});code.setLetterSpacing(.3f);code.setGravity(Gravity.CENTER);code.setMinimumHeight(Ui.dp(this,84));code.setFontFeatureSettings("tnum");code.setImeOptions(EditorInfo.IME_ACTION_DONE);code.setSaveEnabled(false);
        android.graphics.drawable.GradientDrawable outline=Ui.card(this,22);outline.setStroke(Ui.dp(this,2),getColor(R.color.accent));code.setBackground(outline);Ui.add(l,code,12);
        error=Ui.text(this,notice,15,22,600,R.color.ink);error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);Ui.show(error,!notice.isEmpty());Ui.add(l,error,12);
        Ui.add(l,Ui.text(this,"Pair once. DiLu Audio remembers this TV when you reopen it.",14,20,400,R.color.muted),12);
        Ui.spring(l,28);
        LinearLayout connect=Ui.button(this,"Connect",0,true,60,()->connect(search==TYPING?ip.getText().toString().trim():found,code.getText().toString()));Ui.add(l,connect,0);
        Changed changed=new Changed(){void changed(String s){hideError();refresh.run();}};code.addTextChangedListener(changed);ip.addTextChangedListener(changed);
        code.setOnEditorActionListener((v,id,e)->{if(connect.isEnabled())connect.performClick();return true;});

        boolean stale=!notice.isEmpty();connecting=false;
        refresh=()->{
            boolean typing=search==TYPING;
            Ui.show(name,!typing);Ui.show(detail,!typing);Ui.show(ip,typing);Ui.show(spin,search==SEARCHING);Ui.show(ok,search==FOUND);Ui.show(type,!typing);
            Ui.setText(name,search==SEARCHING?"Looking for your TV":search==MISSING?"No TV found":"DiLu Audio TV");
            Ui.setText(detail,search==SEARCHING?"This takes a few seconds":search==MISSING?"Check that both are on the same Wi-Fi, or type the address shown on the TV.":"Found at "+found);
            Ui.setText(Ui.label(connect),connecting?"Connecting\u2026":"Connect");
            Ui.enable(connect,!connecting&&code.length()==6&&(typing?ip.length()>0:search==FOUND));
        };
        if(paired()){Ui.add(l,textButton("Forget saved TV",()->{
            if(session()!=null){Toast.makeText(this,"Stop playback first",Toast.LENGTH_SHORT).show();return;}
            prefs.edit().remove("receiverToken").remove("receiverId").remove("ip").apply();render();
        }),8);}
        if(stale){found=address();search=FOUND;notice="";}else search();
    }
    TextView error;
    void hideError(){if(error!=null)Ui.show(error,false);}
    TextView textButton(String s,Runnable r){TextView t=Ui.text(this,s,15,22,600,R.color.accent);t.setGravity(Gravity.CENTER_VERTICAL);t.setMinimumHeight(Ui.dp(this,48));t.setPadding(Ui.dp(this,4),0,Ui.dp(this,4),0);t.setBackground(Ui.pressable(this,0,Ui.dp(this,12)));Ui.click(t,r);return t;}

    /** Asks the TV for its status, which it answers only when the code is right. */
    void connect(String host,String pin){
        connecting=true;hideError();refresh.run();
        new Thread(()->{
            String problem="";
            JSONObject response=null;
            try{response=Core.request(host,pin,Core.j("op","pair"));if(!ReceiverPair.valid(response.optString("token"))||response.optString("receiverId").isEmpty())throw new java.io.IOException();}
            catch(Exception e){problem=String.valueOf(e.getMessage()).contains("Incorrect pairing code")?"That code doesn\u2019t match. Check the number on the TV.":"Couldn\u2019t reach the TV. Check that DiLu Audio is open on it.";}
            String result=problem;JSONObject pair=response;
            h.post(()->{
                connecting=false;if(isDestroyed()||screen()!=CONNECT)return;
                if(!result.isEmpty()){Ui.setText(error,result);Ui.show(error,true);refresh.run();return;}
                prefs.edit().putString("ip",host).putString("receiverToken",pair.optString("token")).putString("receiverId",pair.optString("receiverId")).remove("pin").apply();
                int next=state.pending;back();
                if(next==PLAY)play(false);else if(next==TEST){if(screen()!=DELAY)go(DELAY);play(true);}
            });
        },"DiLu connect").start();
    }
    void search(){
        stopDiscovery();search=SEARCHING;refresh.run();
        try{
            nsd=(NsdManager)getSystemService(NSD_SERVICE);
            NsdManager.DiscoveryListener mine=new NsdManager.DiscoveryListener(){
                final NsdManager.DiscoveryListener self=this;
                public void onDiscoveryStarted(String s){}
                public void onDiscoveryStopped(String s){}
                public void onStartDiscoveryFailed(String s,int e){runOnUiThread(()->{if(discovery==self){discovery=null;finishSearch("");}});}
                public void onStopDiscoveryFailed(String s,int e){}
                public void onServiceLost(NsdServiceInfo i){}
                public void onServiceFound(NsdServiceInfo i){
                    try{nsd.resolveService(i,new NsdManager.ResolveListener(){
                        public void onResolveFailed(NsdServiceInfo x,int e){}
                        public void onServiceResolved(NsdServiceInfo x){runOnUiThread(()->{if(discovery==self&&x.getHost()!=null)finishSearch(x.getHost().getHostAddress());});}
                    });}catch(Exception ignored){}
                }
            };
            discovery=mine;nsd.discoverServices("_dilu._tcp.",NsdManager.PROTOCOL_DNS_SD,mine);
            searchTimeout=()->{if(discovery==mine)finishSearch("");};h.postDelayed(searchTimeout,7000);
        }catch(Exception e){finishSearch("");}
    }
    void finishSearch(String address){stopDiscovery();found=address;search=address.isEmpty()?MISSING:FOUND;refresh.run();}
    void stopDiscovery(){
        if(searchTimeout!=null)h.removeCallbacks(searchTimeout);searchTimeout=null;
        if(discovery!=null){try{nsd.stopServiceDiscovery(discovery);}catch(Exception ignored){}discovery=null;}
    }

    // ---------- settings ----------

    void buildSettings(){
        LinearLayout l=page(20,"Settings");
        Ui.addWrapped(l,top(Ui.roundButton(this,R.drawable.ic_back,"Back",this::back),false),0);Ui.add(l,Ui.heading(this,"Settings",34,42,800),16);
        LinearLayout playing=Ui.col(this);Ui.add(l,playing,24);Ui.add(playing,Ui.heading(this,"Playing now",20,26,700),0);
        String[] names={"Picture","Sound","Loaded ahead","TV response","Estimated drift"};TextView[] values=new TextView[names.length];
        for(int i=0;i<names.length;i++){
            LinearLayout row=Ui.row(this);row.setMinimumHeight(Ui.dp(this,58));row.setPadding(0,Ui.dp(this,8),0,Ui.dp(this,8));row.setFocusable(true);
            row.addView(Ui.text(this,names[i],16,22,600,R.color.ink),Ui.size(Ui.WRAP,Ui.WRAP));Ui.gap(row,16);values[i]=Ui.text(this,"",16,22,400,R.color.muted);values[i].setGravity(Gravity.END);row.addView(values[i],Ui.weight());
            Ui.add(playing,row,i==0?4:0);if(i<names.length-1)Ui.addDivider(playing,0);
        }
        Ui.add(l,Ui.heading(this,"App",20,26,700),22);
        LinearLayout card=Ui.col(this);card.setBackground(Ui.card(this,22));card.setPadding(Ui.dp(this,16),Ui.dp(this,18),Ui.dp(this,16),Ui.dp(this,16));Ui.add(l,card,12);
        LinearLayout row=Ui.row(this);row.addView(new LogoMarkView(this,getColor(R.color.accent),44));Ui.gap(row,14);LinearLayout words=Ui.col(this);Ui.add(words,Ui.text(this,"DiLu Audio",17,24,600,R.color.ink),0);Ui.add(words,Ui.text(this,"Version "+version(this),14,20,400,R.color.muted),0);row.addView(words,Ui.weight());Ui.add(card,row,0);
        Ui.add(card,Ui.button(this,"Check for updates",R.drawable.ic_update,false,52,()->{
            AudioService a=session();
            if(a!=null&&a.wanted)new AlertDialog.Builder(this).setTitle("Stop playback first").setMessage("Stop the current session before installing an update.").setPositiveButton("OK",null).show();
            else Updater.check(this);
        }),16);
        Ui.add(card,Ui.button(this,"Share sync diagnostics",0,false,52,()->{
            AudioService a=session();String report=a==null?"No active session":a.diagnostics();
            Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,report);
            startActivity(Intent.createChooser(share,"Share sync diagnostics"));
        }),8);
        refresh=()->{
            AudioService a=session();Ui.show(playing,a!=null);if(a==null)return;
            Ui.setText(values[0],a.videoInfo);Ui.setText(values[1],Core.audioInfo(a.p.getAudioFormat()));
            Ui.setText(values[2],"Phone "+Core.buffer(a.p)/1000+" s, TV "+a.remoteBuffer/1000+" s");Ui.setText(values[3],a.rtt+" ms");Ui.setText(values[4],ms((int)a.drift));
        };
    }
    static String version(Context c){try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}catch(Exception e){return "";}}
}
