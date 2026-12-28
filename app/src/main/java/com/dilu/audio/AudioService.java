package com.dilu.audio;
import android.app.*;
import android.content.*;
import android.os.*;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import androidx.media3.common.Player;
import androidx.media3.common.C;
import org.json.JSONArray;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.common.util.UnstableApi;
import androidx.annotation.OptIn;
import org.json.JSONObject;
import java.util.concurrent.*;
import java.util.*;

@OptIn(markerClass=UnstableApi.class)
public class AudioService extends Service {
    static AudioService instance;
    ExoPlayer p; Handler h=new Handler(Looper.getMainLooper()); ExecutorService net=Executors.newSingleThreadExecutor();
    String host="",pin="",url="",title="",message="Ready",subtitle="",videoInfo="Waiting for video format…"; JSONArray subtitleTracks=new JSONArray(); int subtitleGroup=-2, subtitleTrack, audioGroup=-2, audioTrack; boolean lost;boolean subtitlePending, pausePending, everPlayed, forceAlign; JSONObject headers=new JSONObject();
    int offset=200; long session, epoch, remoteBuffer, drift, rtt, clockOffset, phaseAt, lastRemotePos, maxCommonBuffer, lastGrowth; boolean busy,wanted,loaded,aligning,starting,playing,closed; int target=Core.START_MS; Runnable localStart; float lastSpeed=1f;
    MediaSession media; long lastNotify;
    @Override public void onCreate(){super.onCreate();instance=this;p=Core.player(this,true);
        media=new MediaSession(this,"DiLu Audio");
        media.setCallback(new MediaSession.Callback(){public void onPlay(){resume();}public void onPause(){pause();}public void onSeekTo(long ms){seek(ms);}public void onStop(){stopSession();}});
        media.setActive(true);
        p.addListener(new Player.Listener(){@Override public void onPlayWhenReadyChanged(boolean play,int reason){if(!play&&wanted&&(reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY||reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS))pause();}});
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(new NotificationChannel("dilu","DiLu playback",NotificationManager.IMPORTANCE_LOW));
        startForeground(42,notification());h.post(tick);
    }
    @Override public int onStartCommand(Intent i,int flags,int id){if(i!=null){String a=i.getAction();if("pause".equals(a))pause();if("play".equals(a))resume();if("stop".equals(a))stopSession();}return START_NOT_STICKY;}
    @Override public IBinder onBind(Intent i){return null;}
    Notification notification(){
        Intent open=new Intent(this,PhoneActivity.class);PendingIntent content=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent toggle=PendingIntent.getService(this,1,new Intent(this,AudioService.class).setAction(wanted?"pause":"play"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,AudioService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"dilu").setSmallIcon(R.drawable.ic_dilu_mark).setColor(0xffa7dbd0).setContentTitle(title.isEmpty()?"DiLu Audio":title).setContentText(display()).setContentIntent(content).setOngoing(wanted).setStyle(new Notification.MediaStyle().setMediaSession(media.getSessionToken()).setShowActionsInCompactView(0,1)).addAction(new Notification.Action.Builder(null,wanted?"Pause":"Play",toggle).build()).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build();
    }
    interface Result{void done(JSONObject r,long start,long end);}
    void send(JSONObject req,Result cb){
        if(busy)return;try{req.put("session",session);}catch(Exception ignored){}busy=true;long e=epoch;String a=host,b=pin;
        net.execute(()->{JSONObject r=null;long start=Core.now();String err="";try{r=Core.request(a,b,req);}catch(Exception ex){err=ex.getMessage()==null?"Connection unavailable":ex.getMessage();}long end=Core.now();JSONObject out=r;String error=err;
            h.post(()->{busy=false;if(closed||e!=epoch)return;lost=out==null;if(out==null){cancelStart();p.pause();playing=false;aligning=false;message="TV connection: "+error;return;}cb.done(out,start,end);});});
    }
    /** Short status for the screen and the notification. Display only; it never affects sync. */
    String display(){
        if(url.isEmpty())return "Stopped";
        if(lost)return "TV not responding";
        if(message.startsWith("Playback error"))return "Can\u2019t play this video";
        if(!wanted)return message.equals("Finished")?"Finished":"Paused";
        if(playing&&!starting)return Math.abs(drift)<=60?"In sync":"Adjusting";
        return everPlayed?"Loading":"Getting ready";
    }
    void cancelStart(){if(localStart!=null)h.removeCallbacks(localStart);localStart=null;starting=false;}
    void invalidate(){epoch++;cancelStart();p.pause();playing=false;aligning=false;}
    void start(String host,String pin,String url,String title,JSONObject headers,int offset,String subtitle){
        invalidate();this.host=host;this.pin=pin;this.url=url;this.title=title;this.headers=headers;this.offset=offset;this.subtitle=subtitle;subtitleTracks=new JSONArray();subtitleGroup=-2;audioGroup=-2;lost=false;videoInfo="Waiting for video format…";subtitlePending=false;pausePending=false;everPlayed=false;forceAlign=false;Core.choose(p,C.TRACK_TYPE_AUDIO,-2,0);session=Core.now();wanted=true;loaded=false;phaseAt=Core.now();target=Core.CALIBRATION.equals(url)?5000:Core.START_MS;message="Connecting to TV…";p.stop();p.clearMediaItems();
    }
    void pause(){wanted=false;invalidate();pausePending=true;message="Paused";if(!busy&&loaded)send(Core.j("op","pause"),(r,s,e)->{pausePending=false;});}
    void resume(){if(url.isEmpty()||wanted)return;wanted=true;invalidate();target=everPlayed?Core.RESUME_MS:Core.START_MS;phaseAt=Core.now();message="Resuming…";}
    void seek(long ms){if(!loaded)return;invalidate();p.seekTo(Math.max(0,ms));forceAlign=true;target=Core.RECOVER_MS;phaseAt=Core.now();message="Seeking…";}
    void setOffset(int value){if(offset==value)return;offset=value;resync();}
    void resync(){if(wanted){invalidate();forceAlign=true;target=Core.RESUME_MS;phaseAt=Core.now();}}
    void selectSubtitle(int group,int track){if(!loaded)return;subtitleGroup=group;subtitleTrack=track;subtitlePending=true;}
    void selectAudio(int group,int track){if(!loaded)return;if(Core.choose(p,C.TRACK_TYPE_AUDIO,group,track)){audioGroup=group;audioTrack=track;invalidate();forceAlign=true;target=Core.RESUME_MS;phaseAt=Core.now();}}
    void stopSession(){invalidate();wanted=false;String a=host,b=pin;boolean had=loaded;loaded=false;url="";title="";message="Stopped";p.stop();p.clearMediaItems();
        long oldSession=session;if(had)new Thread(()->{try{Core.request(a,b,Core.j("op","stop","session",oldSession));}catch(Exception ignored){}},"DiLu stop").start();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    boolean buffered(long time,long duration,long pos,boolean complete,long target){long remaining=duration>0?Math.max(0,duration-pos):Long.MAX_VALUE;return complete||time>=Math.min(target,Math.max(0,remaining-1000));}
    Runnable tick=new Runnable(){public void run(){
        if(closed)return;
        if(!busy&&!url.isEmpty())cycle();
        if(Core.now()-lastNotify>1500){lastNotify=Core.now();media.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_STOP).setState(p.isPlaying()?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,p.getCurrentPosition(),p.isPlaying()?1f:0f).build());((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(42,notification());}
        h.postDelayed(this,250);
    }};
    void cycle(){
        if(!loaded){
            if(!wanted)return;
            send(Core.j("op","load","url",url,"title",title,"headers",headers,"subtitle",subtitle,"session",session,"pos",0),(r,s,e)->{
                loaded=true;Core.load(p,this,url,title,headers,0);phaseAt=Core.now();message="Prebuffering…";
            });return;
        }
        send(Core.j("op","status"),(r,s,e)->{
            rtt=e-s;clockOffset=SyncPolicy.clockOffset(s,e,r.optLong("clock"));remoteBuffer=r.optLong("buffer");lastRemotePos=r.optLong("pos");videoInfo=r.optString("video","Update the TV receiver to v0.2.0");if(r.optJSONArray("subtitles")!=null)subtitleTracks=r.optJSONArray("subtitles");
            if(r.optLong("session")!=session){loaded=false;invalidate();return;}
            if(pausePending||(!wanted&&(r.optBoolean("pending")||r.optBoolean("playing")))){send(Core.j("op","pause"),(rr,ss,ee)->{pausePending=false;});return;}
            if(subtitlePending){int g=subtitleGroup,t=subtitleTrack;subtitlePending=false;send(Core.j("op","subtitle","group",g,"track",t),(rr,ss,ee)->{});return;}
            if(!wanted)return;
            if(p.getPlayerError()!=null||!r.optString("error").isEmpty()){wanted=false;invalidate();message="Playback error: "+(p.getPlayerError()!=null?p.getPlayerError().getErrorCodeName():r.optString("error"));send(Core.j("op","pause"),(rr,ss,ee)->{});return;}
            if(p.getPlaybackState()==Player.STATE_ENDED){wanted=false;invalidate();message="Finished";send(Core.j("op","pause"),(rr,ss,ee)->{});return;}
            if(starting){if(Core.now()-phaseAt<1500+Math.abs(offset))return;starting=false;playing=p.isPlaying()&&r.optBoolean("playing");if(playing)everPlayed=true;if(!playing){aligning=false;return;}}
            if(playing){
                if(!p.isPlaying()||!r.optBoolean("playing")){invalidate();target=Core.RECOVER_MS;phaseAt=Core.now();message="Recovering buffer…";send(Core.j("op","pause"),(rr,ss,ee)->{});return;}
                long expected=p.getCurrentPosition()-rtt/2-offset;drift=expected-lastRemotePos;
                if(Math.abs(drift)>450&&rtt<200){invalidate();forceAlign=true;target=Core.RESUME_MS;phaseAt=Core.now();message="Resynchronizing…";send(Core.j("op","pause"),(rr,ss,ee)->{});return;}
                float speed=SyncPolicy.correction(drift);
                if(rtt<200&&Math.abs(speed-lastSpeed)>.003){lastSpeed=speed;send(Core.j("op","speed","speed",speed),(rr,ss,ee)->{});}
                message="Playing · estimated drift "+drift+" ms";return;
            }
            p.pause();
            long desired=SyncPolicy.videoPosition(p.getCurrentPosition(),offset);
            if(!aligning){
                aligning=true;phaseAt=Core.now();maxCommonBuffer=0;lastGrowth=phaseAt;
                if(r.optBoolean("playing")||r.optBoolean("pending")){aligning=false;send(Core.j("op","pause"),(rr,ss,ee)->{});return;}
                if(SyncPolicy.shouldSeek(lastRemotePos,desired,forceAlign)){send(Core.j("op","seek","pos",desired),(rr,ss,ee)->{forceAlign=false;});return;}forceAlign=false;
            }
            if(r.optBoolean("playing")){send(Core.j("op","pause"),(rr,ss,ee)->{});return;}
            long wait=Core.now()-phaseAt;
            long gate=target;
            // Byte-limited high-bitrate files cannot always queue the requested buffer without excessive memory.
            long common=Math.min(Core.buffer(p),remoteBuffer);
            if(common>maxCommonBuffer+1500){maxCommonBuffer=common;lastGrowth=Core.now();}
            gate=SyncPolicy.gate(target,wait,Core.now()-lastGrowth,common);
            boolean localReady=p.getPlaybackState()==Player.STATE_READY&&SyncPolicy.buffered(Core.buffer(p),p.getDuration(),p.getCurrentPosition(),p.getBufferedPercentage()==100,gate);
            boolean tvReady=r.optBoolean("ready")&&SyncPolicy.buffered(remoteBuffer,r.optLong("duration"),lastRemotePos,r.optBoolean("complete"),gate);
            message="Buffering · phone "+Core.buffer(p)/1000+"s / TV "+remoteBuffer/1000+"s (goal "+gate/1000+"s)";
            if(localReady&&tvReady){
                long at=Core.now()+SyncPolicy.startLead(rtt);long extra=SyncPolicy.videoStartDelay(p.getCurrentPosition(),offset);long tvAt=at+clockOffset+extra;long audioAt=at+SyncPolicy.audioStartDelay(p.getCurrentPosition(),offset);
                send(Core.j("op","go","at",tvAt),(rr,ss,ee)->{
                    if(Core.now()>=at){aligning=false;send(Core.j("op","pause"),(x,y,z)->{});return;}
                    starting=true;phaseAt=Core.now();lastSpeed=1;localStart=()->{if(wanted)p.play();};h.postDelayed(localStart,Math.max(0,audioAt-Core.now()));message="Starting together…";
                });
            }
        });
    }
    @Override public void onDestroy(){closed=true;cancelStart();h.removeCallbacksAndMessages(null);net.shutdownNow();media.release();p.release();instance=null;super.onDestroy();}
}
