import io.github.brijoe.psrift.stream.StreamTelemetry;

public final class StreamTelemetryTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        StreamTelemetry t=new StreamTelemetry();
        check(t.snapshot(0).stale,"missing sample stale");
        check(t.format(true,0).contains("—"),"unknown values not zero");
        t.sample(1000,12f,0f,3f,60,4f,8f,20f,12f);
        check(Double.isNaN(t.snapshot(1000).fps),"first frame rate unknown");
        for(int i=1;i<=6;i++)t.sample(1000+i*500,12f,0f,3f,60+i*30,4f,8f,20f,12f);
        StreamTelemetry.Snapshot s=t.snapshot(4000);
        check(Math.abs(s.fps-60)<.01,"counter delta fps");check(s.grade.equals("stable"),"stable sample heuristic");
        check(t.format(false,4000).contains("Connection RTT"),"rtt is not live input latency");
        t.sample(4500,4f,.05f,3f,245,30f,80f,200f,0f);
        check(t.snapshot(4500).grade.equals("poor"),"fluctuation highlighted");
        check(Math.abs(t.snapshot(4500).lossPercent-5)<.01,"loss ratio percentage");
        check(t.snapshot(7501).stale,"stale data hidden");
        check(t.format(false,7501).contains("—"),"stale never shows old measurements as live");
        t.sample(8000,Float.NaN,2f,0,10,-1,-1,Float.POSITIVE_INFINITY,-1);
        s=t.snapshot(8000);check(Double.isNaN(s.fps),"counter reset invalidates fps");
        check(Double.isNaN(s.bitrateMbps)&&Double.isNaN(s.lossPercent)&&Double.isNaN(s.connectionRttMs),"invalid metrics unknown");
        long n=s.samples;t.sample(8000,10,0,2,40,5,6,20,10);check(t.snapshot(8000).samples==n,"duplicate time ignored");
        check(t.summary(false,8000).contains("not end-to-end latency"),"summary qualification");
        StreamTelemetry thirty=new StreamTelemetry(30);
        for(int i=0;i<8;i++)thirty.sample(1000+i*500,5,0,3,30+i*15,10,15,35,10);
        check(thirty.snapshot(4500).grade.equals("stable"),"30fps target not mislabeled poor by60fps thresholds");
        check(Math.abs(thirty.snapshot(4500).fps-30)<.01,"30fps actual counter rate retained");
        System.out.println("StreamTelemetryTest: "+checks+" checks passed");
    }
}
