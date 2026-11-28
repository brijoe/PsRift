import io.github.brijoe.psrift.stream.BrowserChoicePolicy;

public final class BrowserChoicePolicyTest {
    public static void main(String[] args) {
        int checks = 0;
        for (boolean enabled : new boolean[]{false,true}) {
            for (boolean https : new boolean[]{false,true}) {
                for (boolean tabs : new boolean[]{false,true}) {
                    if (BrowserChoicePolicy.supportsFinish(enabled,https,tabs) != (enabled && https && tabs))
                        throw new AssertionError("Capability combination mismatch");
                    checks++;
                }
            }
        }
        for (boolean supported : new boolean[]{false,true}) {
            for (boolean system : new boolean[]{false,true}) {
                if (BrowserChoicePolicy.needsManualReturn(supported,system) != (system || !supported))
                    throw new AssertionError("Manual fallback mismatch");
                checks++;
            }
        }
        System.out.println("BrowserChoicePolicyTest: " + checks + " capability checks passed; no brand dependency");
    }
}
