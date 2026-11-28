import io.github.brijoe.psrift.stream.StreamChordArbiter;
import io.github.brijoe.psrift.stream.VideoFit;
import java.util.*;

public final class StreamUiInputTest {
    private static int checks;
    private static final class Clock implements StreamChordArbiter.Scheduler {
        final List<Runnable> queued=new ArrayList<>();
        public Object schedule(Runnable task,long delay){if(delay!=70)throw new AssertionError("only chord delay");queued.add(task);return task;}
        public void cancel(Object token){queued.remove(token);}
        void advance(){List<Runnable> tasks=new ArrayList<>(queued);queued.clear();for(Runnable r:tasks)r.run();}
    }
    private static void eq(Object actual,Object expected){checks++;if(!Objects.equals(actual,expected))throw new AssertionError(actual+" != "+expected);}
    private static final class Harness {
        final Clock clock=new Clock();final List<String> events=new ArrayList<>();
        final StreamChordArbiter keys=new StreamChordArbiter(1,2,clock,new StreamChordArbiter.Output(){
            public void key(int device,int code,boolean down){events.add(device+":"+code+":"+down);}
            public void openMenu(){events.add("menu");}
        });
    }
    public static void main(String[] args){
        Harness h=new Harness();h.keys.key(7,1,true);eq(h.events,List.of());h.keys.key(7,2,true);eq(h.events,List.of("menu"));h.keys.key(7,1,false);h.keys.key(7,2,false);eq(h.events,List.of("menu"));
        h=new Harness();h.keys.key(7,2,true);h.keys.key(7,1,true);h.keys.key(7,2,true);eq(h.events,List.of("menu"));h.clock.advance();eq(h.events,List.of("menu"));
        h=new Harness();h.keys.key(1,1,true);h.keys.key(1,1,false);eq(h.events,List.of("1:1:true","1:1:false"));h.clock.advance();eq(h.events.size(),2);
        h=new Harness();h.keys.key(1,1,true);h.keys.key(1,1,true);h.clock.advance();h.keys.key(1,1,true);eq(h.events,List.of("1:1:true"));h.keys.key(1,1,false);eq(h.events,List.of("1:1:true","1:1:false"));
        h=new Harness();h.keys.key(1,5,true);eq(h.events,List.of("1:5:true"));h.keys.key(1,5,true);h.keys.key(1,5,false);h.keys.key(1,5,false);eq(h.events,List.of("1:5:true","1:5:false"));
        h=new Harness();h.keys.key(1,1,true);h.keys.key(2,2,true);h.clock.advance();eq(h.events,List.of("1:1:true","2:2:true"));
        h=new Harness();h.keys.key(1,1,true);Runnable stale=h.clock.queued.get(0);h.keys.reset();h.keys.key(1,1,true);stale.run();eq(h.events,List.of());h.clock.advance();eq(h.events,List.of("1:1:true"));h.keys.reset();eq(h.events,List.of("1:1:true","1:1:false"));
        h=new Harness();h.keys.key(1,1,true);h.keys.reset();h.clock.advance();h.keys.key(1,1,false);eq(h.events,List.of());
        h=new Harness();h.keys.key(1,1,true);h.clock.advance();h.keys.key(1,2,true);h.clock.advance();eq(h.events,List.of("1:1:true","1:2:true"));
        eq(Arrays.toString(VideoFit.inside(1920,1080)),"[1920, 1080]");eq(Arrays.toString(VideoFit.inside(1280,800)),"[1280, 720]");eq(Arrays.toString(VideoFit.inside(2560,1080)),"[1920, 1080]");eq(Arrays.toString(VideoFit.inside(0,800)),"[0, 0]");
        System.out.println("StreamUiInputTest: "+checks+" checks passed");
    }
}
