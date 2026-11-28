import io.github.brijoe.psrift.stream.StreamProfile;
public final class StreamProfileTest {
 private static int checks;
 private static void check(boolean value){checks++;if(!value)throw new AssertionError("profile check "+checks);}
 public static void main(String[] args){
  check(StreamProfile.fromPreference(null)==StreamProfile.BALANCED);
  check(StreamProfile.fromPreference("invalid")==StreamProfile.BALANCED);
  for(StreamProfile p:StreamProfile.values()){
   check(StreamProfile.fromPreference(p.name())==p);check(p.fps==60);
   check(p.detail(false).contains((p.bitrateKbps/1000)+" Mbps"));
  }
  check(StreamProfile.SMOOTH.width==1280&&StreamProfile.SMOOTH.height==720&&StreamProfile.SMOOTH.bitrateKbps==10000);
  check(StreamProfile.BALANCED.width==1920&&StreamProfile.BALANCED.height==1080&&StreamProfile.BALANCED.bitrateKbps==15000);
  check(StreamProfile.SHARP.width==1920&&StreamProfile.SHARP.height==1080&&StreamProfile.SHARP.bitrateKbps==25000);
  check(StreamProfile.SHARP.label(false).contains("High bitrate"));
  System.out.println("StreamProfileTest: "+checks+" requested-profile checks passed");
 }
}
