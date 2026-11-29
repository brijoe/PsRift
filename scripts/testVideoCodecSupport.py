"""Exercise the actual Android codec-selection helper with host API fault doubles.
Does not verify any device codec, decode latency or stream.
"""
from pathlib import Path
import subprocess
import tempfile

root=Path(__file__).resolve().parents[1]
sources={
'android/os/Build.java':'''package android.os;
public class Build {public static class VERSION {public static int SDK_INT=33;}}
''',
'android/media/MediaCodecList.java':'''package android.media;
public class MediaCodecList {
 public static final int REGULAR_CODECS=0;
 public static MediaCodecInfo[] infos=new MediaCodecInfo[0];public static boolean fail;
 public MediaCodecList(int kind){}
 public MediaCodecInfo[] getCodecInfos(){if(fail)throw new IllegalStateException();return infos;}
}
''',
'android/media/MediaCodecInfo.java':'''package android.media;
public class MediaCodecInfo {
 public boolean encoder,hardware=true,fail,video=true,supported=true;
 public String[] types={"video/hevc"};
 public boolean isEncoder(){if(fail)throw new IllegalStateException();return encoder;}
 public boolean isHardwareAccelerated(){return hardware;}
 public String[] getSupportedTypes(){return types;}
 public CodecCapabilities getCapabilitiesForType(String type){return new CodecCapabilities(this);}
 public static class CodecCapabilities {
  private final MediaCodecInfo owner;
  public CodecCapabilities(MediaCodecInfo owner){this.owner=owner;}
  public VideoCapabilities getVideoCapabilities(){return owner.video?new VideoCapabilities(owner):null;}
 }
 public static class VideoCapabilities {
  private final MediaCodecInfo owner;
  public VideoCapabilities(MediaCodecInfo owner){this.owner=owner;}
  public boolean areSizeAndRateSupported(int w,int h,double fps){return owner.supported&&w<=1920&&h<=1080&&fps<=60;}
 }
}
''',
'VideoCodecSupportTest.java':'''import android.media.*;
import android.os.Build;
import io.github.brijoe.psrift.stream.VideoCodecSupport;
public final class VideoCodecSupportTest {
 static int checks;
 static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
 static boolean supported(){return VideoCodecSupport.supportsHevc(1920,1080,60);}
 public static void main(String[] args){
  check(!supported(),"empty list");
  MediaCodecInfo decoder=new MediaCodecInfo();MediaCodecList.infos=new MediaCodecInfo[]{decoder};
  check(supported(),"reported hardware HEVC");
  check(!VideoCodecSupport.supportsHevc(0,1080,60),"invalid dimensions");
  check(!VideoCodecSupport.supportsHevc(1920,1080,0),"invalid rate");
  check(!VideoCodecSupport.supportsHevc(3840,2160,60),"unreported size");
  decoder.encoder=true;check(!supported(),"encoder skipped");decoder.encoder=false;
  decoder.hardware=false;check(!supported(),"software decoder skipped on API29+");
  Build.VERSION.SDK_INT=28;check(supported(),"older API capability query works");Build.VERSION.SDK_INT=33;decoder.hardware=true;
  decoder.video=false;check(!supported(),"missing video capabilities");decoder.video=true;
  decoder.types=new String[]{"video/avc"};check(!supported(),"AVC is not HEVC");decoder.types=new String[]{"VIDEO/HEVC"};check(supported(),"mime case insensitive");
  MediaCodecInfo broken=new MediaCodecInfo();broken.fail=true;
  MediaCodecList.infos=new MediaCodecInfo[]{null,broken,decoder};check(supported(),"broken candidate does not hide valid decoder");
  MediaCodecList.fail=true;check(!supported(),"list failure fails closed");
  System.out.println("PASS: "+checks+" codec capability boundary checks. Host doubles only, no actual decode claim.");
 }
}
'''
}
with tempfile.TemporaryDirectory(prefix='PsRiftCodec-') as temp:
 base=Path(temp)
 for name,text in sources.items():
  p=base/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text)
 actual=root/'android/app/src/main/java/io/github/brijoe/psrift/stream/VideoCodecSupport.java'
 subprocess.run(['javac','-d',str(base)]+[str(base/name) for name in sources]+[str(actual)],check=True)
 subprocess.run(['java','-ea','-cp',str(base),'VideoCodecSupportTest'],check=True)
