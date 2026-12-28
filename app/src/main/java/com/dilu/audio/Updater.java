package com.dilu.audio;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Updates are opt-in, HTTPS only, hash checked and signature/package verified before Android installation. */
final class Updater {
    private static final String BASE="https://raw.githubusercontent.com/dioniciogarcia/DiLuAudio/main/updates/";
    private static final String MANIFEST=BASE+"manifest.json";
    private static final long LIMIT=100L*1024*1024;
    private static final AtomicBoolean busy=new AtomicBoolean();
    private static class Asset {
        final String version,url,hash;final long code,bytes;
        Asset(String version,long code,String url,String hash,long bytes){this.version=version;this.code=code;this.url=url;this.hash=hash;this.bytes=bytes;}
    }
    static void check(Activity a){
        if(!busy.compareAndSet(false,true))return;
        ProgressDialog wait=ProgressDialog.show(a,"DiLu Audio","Checking for updates…",true,false);
        new Thread(()->{
            try{
                PackageInfo installed=a.getPackageManager().getPackageInfo(a.getPackageName(),0);
                JSONObject json=new JSONObject(new String(readSmall(MANIFEST,262144),StandardCharsets.UTF_8));
                long code=json.getLong("versionCode");String version=json.getString("versionName");
                if(code<=versionCode(installed)){finish(a,wait,()->show(a,"You're up to date","Installed version: "+installed.versionName));return;}
                String flavor=a.getPackageName().endsWith(".tv")?"tv":"phone";JSONObject item=json.getJSONObject(flavor);
                Asset asset=new Asset(version,code,item.getString("url"),item.getString("sha256"),item.getLong("size"));
                validateAsset(asset);
                finish(a,wait,()->new AlertDialog.Builder(a).setTitle("Update available")
                    .setMessage("DiLu Audio "+asset.version+"\n"+String.format(Locale.US,"%.1f MB",asset.bytes/1000000.0)+"\n\nYour settings will be retained. Android will ask you to confirm installation.")
                    .setNegativeButton("Later",null).setPositiveButton("Download & install",(d,w)->download(a,asset)).show());
            }catch(Exception e){finish(a,wait,()->show(a,"Couldn't check for updates",reason(e)));}
        },"DiLu updater check").start();
    }
    private static void download(Activity a,Asset asset){
        if(!busy.compareAndSet(false,true))return;
        if(!a.getPackageManager().canRequestPackageInstalls()){
            busy.set(false);
            new AlertDialog.Builder(a).setTitle("Allow app updates").setMessage("Android requires permission to install updates from DiLu Audio. Enable Allow from this source, return, then select Check for updates again.")
                .setNegativeButton("Cancel",null).setPositiveButton("Open settings",(d,w)->{
                    try{a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}
                    catch(Exception e){show(a,"Permission required","Open Settings → Apps → Special app access → Install unknown apps → DiLu Audio.");}
                }).show();return;
        }
        ProgressDialog wait=new ProgressDialog(a);wait.setTitle("Downloading update");wait.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);wait.setMax(100);wait.setCancelable(false);wait.show();
        new Thread(()->{
            File part=null;
            try{
                File dir=new File(a.getCacheDir(),"updates");if(!dir.exists()&&!dir.mkdirs())throw new IOException("Could not create update folder");
                File apk=new File(dir,"update-"+asset.code+".apk");
                if(!apk.isFile()||apk.length()!=asset.bytes||!hash(apk).equalsIgnoreCase(asset.hash)){
                    if(apk.exists()&&!apk.delete())throw new IOException("Could not replace previous update");
                    part=new File(dir,"update-"+asset.code+".part");HttpURLConnection conn=open(asset.url);
                    try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(part)){
                        byte[] buf=new byte[65536];long total=0;int n,shown=-1;
                        while((n=in.read(buf))!=-1){total+=n;if(total>asset.bytes||total>LIMIT)throw new IOException("Unexpected download size");out.write(buf,0,n);int pct=(int)(100*total/asset.bytes);if(pct!=shown){shown=pct;int value=pct;a.runOnUiThread(()->{if(!a.isFinishing())wait.setProgress(value);});}}
                        if(total!=asset.bytes)throw new IOException("Incomplete download");
                    }finally{conn.disconnect();}
                    if(!hash(part).equalsIgnoreCase(asset.hash))throw new IOException("Download checksum did not match");
                    if(!part.renameTo(apk))throw new IOException("Could not save verified update");
                }
                verifyApk(a,apk,asset.code);
                File[] cached=dir.listFiles();if(cached!=null)for(File other:cached)if(!other.equals(apk))other.delete();
                finish(a,wait,()->{
                    try{Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",apk);Intent install=new Intent(Intent.ACTION_VIEW);install.setDataAndType(uri,"application/vnd.android.package-archive");install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);a.startActivity(install);}
                    catch(Exception e){show(a,"Installation unavailable","Android could not open the package installer. Check installation permissions.");}
                });
            }catch(Exception e){if(part!=null)part.delete();finish(a,wait,()->show(a,"Update not installed",reason(e)));}
        },"DiLu updater download").start();
    }
    private static void validateAsset(Asset asset)throws IOException{
        if(!asset.url.startsWith(BASE)||asset.url.contains("..")||!asset.url.endsWith(".apk")||!asset.hash.matches("[a-fA-F0-9]{64}")||asset.bytes<=0||asset.bytes>LIMIT||asset.code<=0)throw new IOException("Invalid update manifest");
    }
    private static HttpURLConnection open(String address)throws IOException{
        URL url=new URL(address);if(!"https".equals(url.getProtocol())||!"raw.githubusercontent.com".equalsIgnoreCase(url.getHost())||!address.startsWith(BASE))throw new IOException("Untrusted update address");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("Cache-Control","no-cache");c.setRequestProperty("Accept-Encoding","identity");
        try{if(c.getResponseCode()!=200)throw new IOException("GitHub returned HTTP "+c.getResponseCode());return c;}catch(IOException e){c.disconnect();throw e;}
    }
    private static byte[] readSmall(String url,int max)throws IOException{HttpURLConnection c=open(url);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("Manifest too large");out.write(b,0,n);}return out.toByteArray();}finally{c.disconnect();}}
    private static String hash(File file)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte x:digest.digest())s.append(String.format(Locale.US,"%02x",x&255));return s.toString();}
    private static long versionCode(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static Set<String> signers(PackageInfo p){Signature[] signatures=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;Set<String> values=new HashSet<>();if(signatures!=null)for(Signature s:signatures)values.add(s.toCharsString());return values;}
    private static void verifyApk(Activity a,File apk,long expected)throws Exception {
        PackageManager pm=a.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo current=pm.getPackageInfo(a.getPackageName(),flags),candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if(candidate==null||!a.getPackageName().equals(candidate.packageName)||versionCode(candidate)!=expected||expected<=versionCode(current))throw new IOException("Wrong app or update version");
        Set<String> old=signers(current),next=signers(candidate);if(old.isEmpty()||!old.equals(next))throw new IOException("Signing certificate does not match installed DiLu Audio");
    }
    private static String reason(Exception e){String m=e.getMessage();return m==null?"Please check your internet connection and try again.":m;}
    private static void show(Activity a,String title,String message){if(!a.isFinishing()&&!a.isDestroyed())new AlertDialog.Builder(a).setTitle(title).setMessage(message).setPositiveButton("OK",null).show();}
    private static void finish(Activity a,ProgressDialog progress,Runnable next){a.runOnUiThread(()->{busy.set(false);if(a.isFinishing()||a.isDestroyed())return;progress.dismiss();next.run();});}
}
