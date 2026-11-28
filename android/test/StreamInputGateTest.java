import io.github.brijoe.psrift.stream.StreamInputGate;

public final class StreamInputGateTest {
    public static void main(String[] args) {
        StreamInputGate gate = new StreamInputGate();
        check(!gate.allowsGameplay(), "initially blocked");
        gate.setFocused(true); check(!gate.allowsGameplay(), "not connected");
        gate.setConnected(true); check(gate.allowsGameplay(), "connected and focused");
        gate.setModal(true); check(!gate.allowsGameplay(), "modal blocks keys axes and touch");
        gate.setFocused(false); gate.setModal(false);
        check(!gate.allowsGameplay(), "dismiss before focus does not reopen routing");
        gate.setFocused(true); check(gate.allowsGameplay(), "focus restored");
        gate.setConnected(false); check(!gate.allowsGameplay(), "remote quit blocks input");
        gate.setConnected(true); gate.stop(); check(!gate.allowsGameplay(), "stop locks routing");
        gate.setModal(false); gate.setFocused(true); gate.setConnected(true);
        check(!gate.allowsGameplay(), "late events cannot unlock stopped activity");
        System.out.println("StreamInputGateTest: 9 checks passed");
    }
    private static void check(boolean value, String message) { if(!value)throw new AssertionError(message); }
}
