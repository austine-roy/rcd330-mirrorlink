package dev.mirrorlink.lab;
public final class TouchMapping {
 private TouchMapping(){}
 public static float[] map(int x,int y,int sourceW,int sourceH){
  if(sourceW<1||sourceH<1||sourceW>8192||sourceH>8192||x<0||x>=800||y<0||y>=480)return null;
  double scale=Math.min(800.0/sourceW,480.0/sourceH),left=(800-sourceW*scale)/2,top=(480-sourceH*scale)/2;
  double px=(x-left)/scale,py=(y-top)/scale;
  return px<0||py<0||px>=sourceW||py>=sourceH?null:new float[]{(float)px,(float)py};
 }
}
