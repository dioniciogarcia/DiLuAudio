package com.dilu.audio;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import androidx.media3.common.*;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.*;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;

@OptIn(markerClass=UnstableApi.class)
final class Core {
    static final int PORT=47827;
    static final String CALIBRATION="asset:///calibration.mp4";
    static final int START_MS=15000, RECOVER_MS=8000, RESUME_MS=1000, MAX_MS=180000;
    static long now(){return SystemClock.elapsedRealtime();}
    static JSONObject j(Object... v) {
        JSONObject o=new JSONObject();
        try {for(int i=0;i<v.length;i+=2) o.put((String)v[i],v[i+1]);}catch(Exception e){throw new IllegalArgumentException(e);}
        return o;
    }
    static boolean valid(String s) {
        try {Uri u=Uri.parse(s);return ("http".equalsIgnoreCase(u.getScheme())||"https".equalsIgnoreCase(u.getScheme())) && u.getHost()!=null;}catch(Exception e){return false;}
    }
    static ExoPlayer player(Context c, boolean audio) {
        DefaultLoadControl lc=new DefaultLoadControl.Builder()
            .setBufferDurationsMs(120000,MAX_MS,1000,2000)
            .setTargetBufferBytes(audio?64*1024*1024:128*1024*1024)
            .setPrioritizeTimeOverSizeThresholds(false).build();
        ExoPlayer p=new ExoPlayer.Builder(c).setLoadControl(lc).build();
        p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
            .setTrackTypeDisabled(audio?C.TRACK_TYPE_VIDEO:C.TRACK_TYPE_AUDIO,true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,audio)
            .setMaxAudioChannelCount(2).build());
        p.setWakeMode(C.WAKE_MODE_LOCAL);
        if(audio) {p.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);p.setHandleAudioBecomingNoisy(true);}
        else p.setVolume(0);
        return p;
    }
    static void load(ExoPlayer p, Context c, String url, String title, JSONObject headers, long pos) {load(p,c,url,title,headers,pos,"");}
    static void load(ExoPlayer p, Context c, String url, String title, JSONObject headers, long pos, String subtitle) {
        Map<String,String> h=new HashMap<>();
        if(headers!=null) for(Iterator<String> it=headers.keys();it.hasNext();){String k=it.next();h.put(k,headers.optString(k));}
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setConnectTimeoutMs(15000).setReadTimeoutMs(30000).setDefaultRequestProperties(h).setAllowCrossProtocolRedirects(false);
        MediaItem.Builder itemBuilder=new MediaItem.Builder().setUri(url).setMediaMetadata(new MediaMetadata.Builder().setTitle(title).build());
        if(valid(subtitle)){String path=Uri.parse(subtitle).getPath();String mime=path!=null&&path.toLowerCase(Locale.ROOT).endsWith(".vtt")?MimeTypes.TEXT_VTT:MimeTypes.APPLICATION_SUBRIP;itemBuilder.setSubtitleConfigurations(Collections.singletonList(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle)).setMimeType(mime).setLabel("External subtitles").setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()));}
        MediaItem item=itemBuilder.build();
        p.pause();p.setPlaybackSpeed(1f);p.setMediaSource(new DefaultMediaSourceFactory(c).setDataSourceFactory(new androidx.media3.datasource.DefaultDataSource.Factory(c,http)).createMediaSource(item),Math.max(0,pos));p.prepare();
    }
    static boolean safeSubtitle(String video,String subtitle,JSONObject headers){
        if(subtitle==null||subtitle.isEmpty())return true;
        if(!valid(subtitle))return false;
        String path=Uri.parse(subtitle).getPath();if(path==null||!(path.toLowerCase(Locale.ROOT).endsWith(".srt")||path.toLowerCase(Locale.ROOT).endsWith(".vtt")))return false;
        if(headers==null||headers.length()==0)return true;
        Uri a=Uri.parse(video),b=Uri.parse(subtitle);return Objects.equals(a.getScheme(),b.getScheme())&&Objects.equals(a.getHost(),b.getHost())&&a.getPort()==b.getPort();
    }
    static String codec(Format f){
        if(f==null)return "";
        String m=f.sampleMimeType==null?"":f.sampleMimeType;
        switch(m){case "video/avc":return "H.264 / AVC";case "video/hevc":return "H.265 / HEVC";case "video/av01":return "AV1";case "video/x-vnd.on2.vp9":return "VP9";case "video/dolby-vision":return "Dolby Vision";case "audio/mp4a-latm":return "AAC";case "audio/ac3":return "AC-3";case "audio/eac3":return "E-AC-3";case "audio/eac3-joc":return "E-AC-3 / Atmos";case "audio/vnd.dts":return "DTS";case "audio/vnd.dts.hd":return "DTS-HD";case "audio/true-hd":return "TrueHD";case "audio/opus":return "Opus";case "audio/flac":return "FLAC";case "application/x-subrip":return "SRT";case "text/vtt":return "WebVTT";case "text/x-ssa":return "ASS / SSA";case "application/pgs":return "PGS";case "application/dvbsubs":return "DVB";default:return m.isEmpty()?(f.codecs==null?"Unknown":f.codecs):m.substring(m.indexOf('/')+1);}
    }
    static String language(Format f){if(f==null||f.language==null||f.language.isEmpty()||"und".equals(f.language))return "";Locale l=Locale.forLanguageTag(f.language);String s=l.getDisplayLanguage(Locale.ENGLISH);return s.isEmpty()?f.language:s;}
    static String bitrate(Format f){int b=f.averageBitrate>0?f.averageBitrate:f.peakBitrate;return b<=0?"":(b>=1000000?String.format(Locale.US," · %.1f Mbps",b/1000000.0):" · "+(b/1000)+" kbps");}
    static String videoInfo(Format f){
        if(f==null)return "Waiting for video format…";
        String tier=f.width>=3840||f.height>=2160?"4K":f.width>=2560||f.height>=1440?"1440p":f.width>=1920||f.height>=1080?"1080p":f.width>=1280||f.height>=720?"720p":f.height>0?f.height+"p":"";
        String resolution=f.width>0&&f.height>0?tier+" ("+f.width+" × "+f.height+") · ":"";
        String fps=f.frameRate>0?String.format(Locale.US," · %.2f fps",f.frameRate):"";
        String hdr=f.colorInfo==null?"":f.colorInfo.colorTransfer==C.COLOR_TRANSFER_ST2084?" · HDR (PQ)":f.colorInfo.colorTransfer==C.COLOR_TRANSFER_HLG?" · HDR (HLG)":"";
        String container=f.containerMimeType==null?"":f.containerMimeType.contains("matroska")?" · MKV":f.containerMimeType.contains("mp4")?" · MP4":f.containerMimeType.contains("webm")?" · WebM":"";
        return resolution+codec(f)+fps+hdr+bitrate(f)+container;
    }
    static String audioInfo(Format f){
        if(f==null)return "Waiting for audio format…";
        String channels=f.channelCount==1?" · Mono":f.channelCount==2?" · Stereo":f.channelCount>2?" · "+f.channelCount+" ch":"";
        String rate=f.sampleRate>0?String.format(Locale.US," · %.1f kHz",f.sampleRate/1000.0):"";
        String lang=language(f);return codec(f)+channels+rate+bitrate(f)+(lang.isEmpty()?"":" · "+lang);
    }
    static JSONArray tracks(ExoPlayer p,int type){
        JSONArray arr=new JSONArray();List<Tracks.Group> groups=p.getCurrentTracks().getGroups();
        for(int g=0;g<groups.size();g++){Tracks.Group group=groups.get(g);if(group.getType()!=type)continue;
            for(int t=0;t<group.length;t++){Format f=group.getTrackFormat(t);String lang=language(f),label=f.label==null?"":f.label;
                String name=type==C.TRACK_TYPE_AUDIO?audioInfo(f):((lang.isEmpty()?"Unknown language":lang)+(label.isEmpty()?"":" · "+label)+" · "+codec(f)+((f.selectionFlags&C.SELECTION_FLAG_FORCED)!=0?" · Forced":""));
                arr.put(j("group",g,"track",t,"label",name,"language",lang,"selected",group.isTrackSelected(t),"supported",group.isTrackSupported(t)));
            }
        }return arr;
    }
    static boolean choose(ExoPlayer p,int type,int g,int t){
        TrackSelectionParameters.Builder b=p.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type);
        if(g==-1){b.setTrackTypeDisabled(type,true);p.setTrackSelectionParameters(b.build());return true;}
        b.setTrackTypeDisabled(type,false);
        if(g==-2){p.setTrackSelectionParameters(b.build());return true;}
        List<Tracks.Group> groups=p.getCurrentTracks().getGroups();
        if(g<0||g>=groups.size())return false;Tracks.Group group=groups.get(g);
        if(group.getType()!=type||t<0||t>=group.length||!group.isTrackSupported(t))return false;
        b.setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(),t));p.setTrackSelectionParameters(b.build());return true;
    }
    static long buffer(ExoPlayer p){return Math.max(0,p.getBufferedPosition()-p.getCurrentPosition());}
    static boolean ready(ExoPlayer p, long target){
        if(p.getPlaybackState()!=Player.STATE_READY)return false;
        long remaining=p.getDuration()==C.TIME_UNSET?Long.MAX_VALUE:Math.max(0,p.getDuration()-p.getCurrentPosition());
        return buffer(p)>=Math.min(target,Math.max(0,remaining-1000)) || p.getBufferedPercentage()==100;
    }
    static JSONObject request(String host,String pin,JSONObject req)throws Exception {
        req.put("pin",pin);
        try(Socket s=new Socket()){
            s.connect(new InetSocketAddress(host,PORT),1500);s.setSoTimeout(1800);
            BufferedWriter w=new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8));
            w.write(req.toString());w.newLine();w.flush();
            BufferedReader r=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));
            String line=r.readLine();if(line==null)throw new EOFException();
            JSONObject result=new JSONObject(line);if(!result.optBoolean("ok"))throw new IOException(result.optString("error","Receiver rejected request"));return result;
        }
    }
    static float correction(long error) {
        if(Math.abs(error)<=22)return 1f;
        return (float)Math.max(.97,Math.min(1.03,1+error/5000.0));
    }
}
