package dev.mirrorlink.lab;
/** User-selected navigation capture. No Google/CCC affiliation or certification. */
public final class MapsNavigation {
 private static volatile boolean selected;
 public static void select(boolean value){selected=value;}
 public static boolean available(){return selected&&PhoneFrames.active();}
 public static boolean ready(){return available()&&PhoneFrames.snapshot()!=null;}
 public static final String SHORTCUT_XML="<app><appID>0x11</appID><name>Google Maps</name><description>Launches installed Google Maps on the shared phone display; independent uncertified shortcut</description><iconList><icon><mimetype>image/png</mimetype><width>128</width><height>128</height><depth>24</depth><url>/icons/static-test-v1.png</url></icon></iconList><allowedProfileIDs>0</allowedProfileIDs><remotingInfo><protocolID>VNC</protocolID></remotingInfo><appInfo><appCategory>0x00050000</appCategory></appInfo><resourceStatus>free</resourceStatus></app>";
 public static final String XML="<app><appID>0x11</appID><name>Maps navigation bridge</name><description>User-selected Google Maps view; independent uncertified screen-sharing bridge</description><iconList><icon><mimetype>image/png</mimetype><width>128</width><height>128</height><depth>24</depth><url>/icons/static-test-v1.png</url></icon></iconList><allowedProfileIDs>0</allowedProfileIDs><remotingInfo><protocolID>VNC</protocolID></remotingInfo><appInfo><appCategory>0x00050000</appCategory></appInfo><resourceStatus>free</resourceStatus></app>";
}
