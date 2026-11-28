import io.github.brijoe.psrift.stream.DpadState;

public final class DpadStateTest {
    private static int checks;
    private static void eq(int actual, int expected, String label) {
        checks++; if (actual != expected) throw new AssertionError(label + ": " + actual + " != " + expected);
    }
    public static void main(String[] args) {
        eq(DpadState.hatBits(-1, 0), DpadState.LEFT, "left");
        eq(DpadState.hatBits(1, 0), DpadState.RIGHT, "right");
        eq(DpadState.hatBits(0, -1), DpadState.UP, "up");
        eq(DpadState.hatBits(0, 1), DpadState.DOWN, "down");
        eq(DpadState.hatBits(-1, -1), DpadState.LEFT | DpadState.UP, "diagonal");
        eq(DpadState.hatBits(.5f, -.5f), 0, "deadband");
        eq(DpadState.hatBits(Float.NaN, Float.POSITIVE_INFINITY), 0, "invalid axes");
        DpadState dpad = new DpadState();
        dpad.hat(1, 1, 0);eq(dpad.buttons(), DpadState.RIGHT, "hat pressed");
        dpad.hat(1, 0, 0);eq(dpad.buttons(), 0, "hat release");
        dpad.key(1, DpadState.UP, true);dpad.hat(1, 0, -1);
        dpad.key(1, DpadState.UP, false);eq(dpad.buttons(), DpadState.UP, "key release does not clear hat");
        dpad.key(1, DpadState.UP, true);dpad.hat(1, 0, 0);
        eq(dpad.buttons(), DpadState.UP, "hat release does not clear key");
        dpad.key(1, DpadState.UP, false);eq(dpad.buttons(), 0, "both sources release");
        dpad.key(1, DpadState.DOWN, true);dpad.key(1, DpadState.DOWN, true);
        eq(dpad.buttons(), DpadState.DOWN, "repeat idempotent");
        dpad.hat(2, -1, 0);dpad.key(1, DpadState.DOWN, false);
        eq(dpad.buttons(), DpadState.LEFT, "device isolation");
        dpad.removeDevice(2);eq(dpad.buttons(), 0, "device detach");
        dpad.hat(1, -1, 1);dpad.clear();eq(dpad.buttons(), 0, "menu/reset neutralize");
        dpad.key(1, ~DpadState.MASK, true);eq(dpad.buttons(), 0, "other buttons excluded");
        System.out.println("DpadStateTest: " + checks + " checks passed");
    }
}
