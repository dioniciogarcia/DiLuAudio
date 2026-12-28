package com.dilu.audio;

/** Pure clock and buffer policy; testable on a normal JVM without Android. */
final class SyncPolicy {
    static long clockOffset(long localSent,long localReceived,long remoteStamp) {
        return remoteStamp-(localSent+(localReceived-localSent)/2);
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
