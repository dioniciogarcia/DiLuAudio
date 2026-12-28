package com.dilu.audio;
public class SyncPolicyTest {
  static int tests=0;
  static void check(boolean ok,String message){tests++;if(!ok)throw new AssertionError(message);}
  public static void main(String[] args){
    check(SyncPolicy.clockOffset(1000,1020,5010)==4000,"clock mapping");
    check(SyncPolicy.videoPosition(0,200)==0,"no negative seek");
    check(SyncPolicy.videoStartDelay(0,200)==200,"initial video start delay");
    check(SyncPolicy.videoPosition(0,-200)==0,"negative offset starts from zero");
    check(SyncPolicy.audioStartDelay(0,-200)==200,"negative offset delays audio");
    check(SyncPolicy.videoPosition(25000,-200)==25200,"negative offset starts TV ahead after seek");
    check(SyncPolicy.videoPosition(25000,200)==24800,"resume alignment");
    check(SyncPolicy.videoStartDelay(25000,200)==0,"resume simultaneous");
    check(SyncPolicy.correction(10)==1f,"deadband");
    check(SyncPolicy.correction(100)>1f,"TV behind speeds up");
    check(SyncPolicy.correction(-100)<1f,"TV ahead slows down");
    check(SyncPolicy.correction(5000)<=1.03f,"correction capped");
    check(SyncPolicy.correction(-5000)>=.97f,"correction bounded");
    check(SyncPolicy.gate(90000,30000,0,40000)==90000,"does not lower healthy startup");
    check(SyncPolicy.gate(90000,50000,5000,40000)==90000,"wait while data arrives");
    check(SyncPolicy.gate(90000,50000,21000,15000)==14000,"plateau lowers goal");
    check(SyncPolicy.gate(90000,190000,1,30000)==29000,"maximum wait fallback");
    check(SyncPolicy.gate(90000,190000,1,1000)==5000,"no start without minimum");
    check(!SyncPolicy.buffered(3000,500000,0,false,90000),"short buffer rejected");
    check(SyncPolicy.buffered(89500,90000,0,false,90000),"near EOF");
    check(SyncPolicy.buffered(1200,2000,0,true,90000),"short complete media");
    check(!SyncPolicy.shouldSeek(10000,10040,false),"resume preserves buffered video");
    check(!SyncPolicy.shouldSeek(10000,10200,false),"minor resume drift is corrected without seeking");
    check(SyncPolicy.shouldSeek(10000,10400,false),"large resume discrepancy aligns");
    check(SyncPolicy.shouldSeek(10000,10040,true),"explicit calibration alignment");
    check(SyncPolicy.startLead(40)==240,"local network fast start");
    check(SyncPolicy.startLead(500)==1100,"slow network bounded start lead");
    check(SyncPolicy.gate(15000,12000,6000,9000)==8500,"fast startup plateau fallback");
    check(SyncPolicy.gate(15000,10000,1000,9000)==15000,"healthy startup retains target");
    check(SyncPolicy.gate(1000,20000,10000,1000)==1000,"fast resume never raises gate");
    SyncPolicy.Clock clock=new SyncPolicy.Clock();
    check(clock.sample(1000,1020,5010),"clean clock sample");
    clock.sample(1100,1122,5111);clock.sample(1200,1224,5212);
    check(!clock.sample(1300,1800,5310),"reject congested sample");
    check(clock.offset==4000,"low delay samples protect clock offset");
    SyncPolicy.Drift drift=new SyncPolicy.Drift();
    check(!drift.sample(700),"single spike never triggers seek");
    check(!drift.sample(5),"spike clears consecutive counter");
    drift.reset();check(!drift.sample(600),"first sustained sample");
    check(!drift.sample(600),"second sustained sample");
    check(drift.sample(600),"third sustained sample realigns");
    drift.reset();check(!drift.sample(15)&&drift.filtered==15,"reset after pause");
    System.out.println(tests+" sync policy checks passed.");
  }
}
