package dev.mirrorlink.lab;
/** Explicit user-selected lifetime; zero means Stop-controlled. Defaults keep lab tests bounded. */
public final class SessionLimits {
 private SessionLimits(){} private static volatile int seconds=180;
 public static void select(boolean continuous){seconds=continuous?0:180;}
 public static int seconds(){return seconds;}
 public static String label(){return seconds==0?"Until stopped":"3-minute test";}
 public static long deadline(long now,long unitsPerSecond){return seconds==0?Long.MAX_VALUE:now+seconds*unitsPerSecond;}
 public static long millis(){return seconds==0?0:seconds*1000L;}
}
