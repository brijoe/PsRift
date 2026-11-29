import io.github.brijoe.psrift.stream.VideoFit;

public final class VideoFitModeTest {
    private static int checks;
    private static void bounds(int w,int h,String mode,int expectedW,int expectedH) {
        int[] actual=VideoFit.forMode(w,h,mode);checks++;
        if(actual[0]!=expectedW||actual[1]!=expectedH)throw new AssertionError(mode+" "+w+"x"+h+" -> "+actual[0]+"x"+actual[1]);
    }
    public static void main(String[] args) {
        bounds(1920,1080,"FIT",1920,1080);
        bounds(1920,1080,"FILL",1920,1080);
        bounds(1920,1080,"STRETCH",1920,1080);
        bounds(1000,1000,"FIT",1000,562);
        bounds(1000,1000,"FILL",1778,1000);
        bounds(1000,1000,"STRETCH",1000,1000);
        bounds(2400,1080,"FIT",1920,1080);
        bounds(2400,1080,"FILL",2400,1350);
        bounds(2400,1080,"STRETCH",2400,1080);
        bounds(1080,1920,"FIT",1080,607);
        bounds(1080,1920,"FILL",3414,1920);
        bounds(1,1,"FIT",1,1);
        bounds(1,1,"FILL",2,1);
        bounds(0,1080,"FILL",0,0);
        bounds(1920,-1,"STRETCH",0,0);
        bounds(1000,1000,null,1000,562);
        bounds(1000,1000,"invalid",1000,562);
        int[] legacy=VideoFit.inside(2400,1080);checks++;
        if(legacy[0]!=1920||legacy[1]!=1080)throw new AssertionError("inside compatibility");
        bounds(Integer.MAX_VALUE,Integer.MAX_VALUE,"FILL",Integer.MAX_VALUE,Integer.MAX_VALUE);
        bounds(Integer.MAX_VALUE,1,"FILL",Integer.MAX_VALUE,1207959552);
        System.out.println("VideoFitModeTest: "+checks+" display-only bounds checks passed");
    }
}
