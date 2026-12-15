package dev.mirrorlink.lab;
import java.io.*;
public final class ShortDisplayTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] body(int length,int major,int minor){byte[] p=new byte[length];if(length>0)p[0]=(byte)major;if(length>1)p[1]=(byte)minor;if(length>=8){p[4]=3;p[5]=32;p[6]=1;p[7]=(byte)224;}return p;}
 static void reject(byte[] p,boolean reference)throws Exception{try{TestScreenServer.parseClientDisplay(p,reference);throw new AssertionError("accepted malformed/disabled");}catch(IOException expected){}}
 public static void main(String[]args)throws Exception {
  for(int minor=0;minor<=1;minor++){
   TestScreenServer.ClientDisplay c=TestScreenServer.parseClientDisplay(body(14,1,minor),true);
   check(c.shortForm&&c.width==800&&c.height==480&&c.major==1&&c.minor==minor,"validated short core");
  }
  for(int n=0;n<22;n++)if(n!=14)reject(body(n,1,0),true);
  reject(body(14,1,0),false);reject(body(14,1,2),true);reject(body(14,1,3),true);reject(body(14,2,0),true);
  reject(body(22,1,4),true);reject(body(22,0,0),true);
  for(boolean ref:new boolean[]{false,true})for(int n:new int[]{22,26,65535})for(int minor=0;minor<=3;minor++) {
   TestScreenServer.ClientDisplay c=TestScreenServer.parseClientDisplay(body(n,1,minor),ref);check(!c.shortForm&&c.width==800&&c.height==480,"full/future framing");
  }
  TestScreenServer.ClientDisplay zero=TestScreenServer.parseClientDisplay(new byte[]{1,0,0,0,0,0,0,0,0,0,0,0,0,0},true);
  check(zero.width==0&&zero.height==0,"zero remains unknown no invented fields");
  System.out.println("SHORT_DISPLAY_PASS exact14/reference-only/version/core/truncation/full/future; socket/frame covered by ReferenceServerTest");
 }
}
