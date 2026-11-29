import io.github.brijoe.psrift.stream.StreamSettings;
public final class StreamSettingsTest {
 static int checks;static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
 static StreamSettings custom(int h,int fps,boolean auto,int kbps){return new StreamSettings("CUSTOM",h,fps,auto,kbps,"H265","FILL","DETAIL");}
 public static void main(String[] args){
  StreamSettings old=new StreamSettings("BALANCED",720,30,true,5000,"H264","FIT","SIMPLE");
  check(old.width==1920&&old.height==1080&&old.fps==60&&old.bitrateKbps==15000,"existing balanced preserved");
  check(new StreamSettings("SMOOTH",1080,30,true,25000,"H264","FIT","SIMPLE").bitrateKbps==10000,"existing smooth preserved");
  check(new StreamSettings("SHARP",720,30,true,5000,"H264","FIT","SIMPLE").bitrateKbps==25000,"existing sharp preserved");
  int[] heights={360,540,720,1080},widths={640,960,1280,1920},rates={2000,6000,10000,15000};
  for(int i=0;i<4;i++)for(int fps:new int[]{30,60}){
   StreamSettings s=custom(heights[i],fps,true,25000);
   check(s.width==widths[i]&&s.height==heights[i],"resolution mapping");check(s.fps==fps,"fps forwarded");
   check(s.bitrateKbps==rates[i]&&s.bitrateAuto,"recommended exact native presets");
   check(s.codec.equals("H265")&&s.displayMode.equals("FILL")&&s.statsMode.equals("DETAIL"),"independent options");
  }
  check(custom(1080,60,false,1).bitrateKbps==2000,"minimum clamp");
  check(custom(1080,60,false,999999).bitrateKbps==100000,"maximum clamp");
  check(custom(720,30,false,17000).bitrateKbps==17000,"manual exact bitrate");
  check(custom(999,120,true,0).height==1080&&custom(999,120,true,0).fps==60,"invalid custom values normalize");
  StreamSettings invalid=new StreamSettings(null,0,0,false,0,null,null,null);
  check(invalid.preset.equals("BALANCED")&&invalid.codec.equals("H264")&&invalid.displayMode.equals("FIT"),"unknown preferences safe defaults");
  check(custom(540,30,false,6000).detail(false).contains("30 fps"),"summary reflects fps");
  check(custom(540,30,false,6000).detail(false).contains("6.0 Mbps"),"summary reflects bitrate");
  System.out.println("StreamSettingsTest: "+checks+" request/migration checks passed");
 }
}
