package com.dilu.audio;

/** Pure clock and buffer policy; testable on a normal JVM without Android. */
final class SyncPolicy {
    static long clockOffset(long localSent,long localReceived,long remoteStamp) {
        return remoteStamp-(localSent+(localReceived-localSent)/2);
    }
    /** Prefer the lowest-delay samples in a short rolling window. */
    static final class Clock {
        final long[] delays=new long[9], offsets=new long[9];
        int count,next;
        long offset,rtt;
        void reset(){count=next=0;offset=rtt=0;}
        boolean sample(long sent,long received,long remote){
            long delay=received-sent;
            if(delay<0||delay>1000||remote<=0)return false;
            delays[next]=delay;offsets[next]=clockOffset(sent,received,remote);
            next=(next+1)%delays.length;count=Math.min(count+1,delays.length);
            long min=Long.MAX_VALUE;for(int i=0;i<count;i++)min=Math.min(min,delays[i]);
            long[] best=new long[count];int n=0;
            for(int i=0;i<count;i++)if(delays[i]<=min+25)best[n++]=offsets[i];
            java.util.Arrays.sort(best,0,n);offset=best[n/2];rtt=min;
            return delay<=Math.min(200,min+60);
        }
    }
    /** Discard isolated disturbances; maintain a filtered playback error. */
    static final class Drift {
        long filtered;int consecutive;boolean initialized;
        void reset(){filtered=0;consecutive=0;initialized=false;}
        boolean sample(long error){
            filtered=initialized?Math.round(filtered*.65+error*.35):error;initialized=true;
            if(Math.abs(error)>450){if(consecutive==0||Long.signum(error)==Long.signum(filtered))consecutive++;else consecutive=1;}
            else consecutive=0;
            return consecutive>=3&&Math.abs(filtered)>350;
        }
    }
    static long videoPosition(long audioPosition,long offset) {
        return audioPosition==0?0:Math.max(0,audioPosition-offset);
    }
    static long videoStartDelay(long audioPosition,long offset) {
        return Math.max(0,offset-audioPosition);
    }
    static long audioStartDelay(long audioPosition,long offset) {
        return audioPosition==0?Math.max(0,-offset):0;
    }
    static boolean shouldSeek(long current,long desired,boolean explicit){return explicit?Math.abs(current-desired)>30:Math.abs(current-desired)>250;}
    static long startLead(long rtt){return Math.max(240,Math.min(1100,rtt*3+100));}
    static float correction(long error) {
        if(Math.abs(error)<=22)return 1f;
        return (float)Math.max(.97,Math.min(1.03,1+error/5000.0));
    }
    static long gate(long target,long elapsed,long stagnant,long commonBuffer) {
        if(target>1000&&target<=15000&&((elapsed>=12000&&stagnant>=5000)||elapsed>=20000))return Math.min(target,Math.max(2000,commonBuffer-500));
        if((elapsed>45000&&stagnant>20000)||elapsed>180000)
            return Math.min(target,Math.max(5000,commonBuffer-1000));
        return target;
    }
    static boolean buffered(long time,long duration,long pos,boolean complete,long target) {
        long remaining=duration>0?Math.max(0,duration-pos):Long.MAX_VALUE;
        return complete||time>=Math.min(target,Math.max(0,remaining-1000));
    }
}
