package dev.mirrorlink.lab;
import android.content.*;import android.content.pm.*;import java.io.*;import java.security.*;import java.security.cert.*;
/** Registers the original installed LG package. Never treats an APK signer as CCC trust. */
public final class InstalledLgApp {
 public static final String PACKAGE="com.lge.mirrordrive";
 private static final String SIGNER="4274243d7a954ac6482866f0cc67ca1843ca94d68a0ee53f837d6740a8134421";
 public static boolean register(Context context){
  try{
   PackageInfo info=context.getPackageManager().getPackageInfo(PACKAGE,PackageManager.GET_SIGNING_CERTIFICATES);
   if(info.signingInfo==null||info.signingInfo.hasMultipleSigners())throw new SecurityException("Unexpected signer set");
   android.content.pm.Signature[] signers=info.signingInfo.getApkContentsSigners();
   if(signers.length!=1||!SIGNER.equals(fingerprint(signers[0].toByteArray())))throw new SecurityException("Original LG signer mismatch");
   if(info.getLongVersionCode()!=12102)throw new SecurityException("Unreviewed LG version");
   Context lg=context.createPackageContext(PACKAGE,0);byte[] encoded;
   try(InputStream in=lg.getAssets().open("self-signed.ccc.crt")){
    ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[2048];int n;
    while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("Certificate bounds");out.write(b,0,n);}encoded=out.toByteArray();
   }
   X509Certificate cert=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(encoded));
   cert.checkValidity();if(cert.getExtensionValue("1.3.6.1.4.1.41577.2.1")==null)throw new CertificateException("No application metadata");
   DiscoveryService.record(context,"LG_APP_REGISTERED originalApkSigner=true certificatePresent=true dateValid=true cccTrustVerified=false certificateSha256="+fingerprint(encoded));
   return true;
  }catch(Exception invalid){DiscoveryService.record(context,"LG_APP_REGISTRATION_FAILED type="+invalid.getClass().getSimpleName());return false;}
 }
 private static String fingerprint(byte[] data)throws Exception{StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(data))s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();}
}
