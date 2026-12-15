package dev.mirrorlink.lab;
public final class SessionLimitsTest {
 static void check(boolean x,String s){if(!x)throw new AssertionError(s);}
 public static void main(String[] args){
  SessionLimits.select(false);check(SessionLimits.deadline(100,1000)==180100,"bounded deadline");
  SessionLimits.select(true);check(SessionLimits.deadline(100,1000)==Long.MAX_VALUE&&SessionLimits.millis()==0,"until stop");
  long token=PhoneFrames.begin(1000);int[] rgb=new int[800*480];check(PhoneFrames.publish(token,rgb,1001),"publish");
  check(PhoneFrames.snapshot(181000000001L)==null,"stale without heartbeat");
  PhoneFrames.heartbeat(token,181000000000L);check(PhoneFrames.snapshot(181000000001L)!=null,"unchanged image with live producer after 3min");
  check(PhoneFrames.snapshot(184000000001L)==null,"dead producer stale");
  PhoneFrames.revoke();PhoneFrames.heartbeat(token,185000000000L);check(PhoneFrames.snapshot(185000000001L)==null,"revoked heartbeat blocked");
  SessionLimits.select(false);System.out.println("SESSION_LIMITS_PASS stop-controlled/bounded/live-unchanged/stale/revoke");
 }
}
