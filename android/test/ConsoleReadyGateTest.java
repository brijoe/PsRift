import io.github.brijoe.psrift.stream.ConsoleReadyGate;
import io.github.brijoe.psrift.stream.WakeCredential;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class ConsoleReadyGateTest {
    private static int checks;
    private static void check(boolean value, String label) { checks++; if(!value)throw new AssertionError(label); }
    public static void main(String[] args) {
        byte[] key=Arrays.copyOf("abcdef12".getBytes(StandardCharsets.US_ASCII),16);
        check(WakeCredential.parse(key)==0xabcdef12L,"nul-terminated hex");
        check(WakeCredential.parse("ffffffffffffffff".getBytes(StandardCharsets.US_ASCII))==-1L,"unsigned bit pattern");
        key[0]='g';boolean rejected=false;try{WakeCredential.parse(key);}catch(IllegalArgumentException e){rejected=true;}check(rejected,"bad hex rejected");
        ConsoleReadyGate g=new ConsoleReadyGate(0);
        check(g.tick(0)==ConsoleReadyGate.Action.WAIT,"initial wait");
        g.observed(false,true);check(g.tick(500)==ConsoleReadyGate.Action.WAKE,"standby sends wake");
        check(g.tick(600)==ConsoleReadyGate.Action.WAIT,"wake does not imply ready");
        check(g.tick(6500)==ConsoleReadyGate.Action.WAKE,"bounded repeat 2");
        check(g.tick(12500)==ConsoleReadyGate.Action.WAKE,"bounded repeat 3");
        check(g.tick(18500)==ConsoleReadyGate.Action.WAIT&&g.wakeCount()==3,"no wake spam");
        g.observed(true,false);check(g.tick(19000)==ConsoleReadyGate.Action.READY,"observed ready");
        check(g.tick(19500)==ConsoleReadyGate.Action.WAIT,"one terminal callback");
        g=new ConsoleReadyGate(0);check(g.tick(3500)==ConsoleReadyGate.Action.DIRECT,"discovery blocked falls back to real session");
        g=new ConsoleReadyGate(0);g.observed(false,true);g.tick(0);check(g.tick(45000)==ConsoleReadyGate.Action.TIMEOUT,"standby timeout");
        g=new ConsoleReadyGate(0);g.cancel();g.observed(true,false);check(g.tick(0)==ConsoleReadyGate.Action.CANCELLED,"cancel wins late ready");
        g=new ConsoleReadyGate(0);g.observed(true,false);check(g.tick(0)==ConsoleReadyGate.Action.READY&&g.wakeCount()==0,"awake console not woken");
        System.out.println("ConsoleReadyGateTest: "+checks+" checks passed");
    }
}
