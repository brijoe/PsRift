import io.github.brijoe.psrift.stream.VideoReadiness;

public final class VideoReadinessTest {
    private static int checks;
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
    public static void main(String[] args) {
        VideoReadiness r = new VideoReadiness();
        check(!r.hasFirstFrame(), "initial not ready");
        check(!r.firstFrameTimedOut(90000), "discovery/wake time is not first-frame deadline");
        r.connected(1000);
        check(!r.rendered(0, 1100), "zero counter not video");
        check(!r.firstFrameTimedOut(20999), "deadline not early");
        check(r.firstFrameTimedOut(21000), "handshake without video times out");
        r = new VideoReadiness(); r.connected(0); r.connected(15000);
        check(r.firstFrameTimedOut(20000), "duplicate connection cannot extend deadline");
        r = new VideoReadiness(); r.connected(100);
        check(r.rendered(1, 200), "real first decoder frame");
        check(r.hasFirstFrame() && !r.firstFrameTimedOut(999999), "first frame removes startup timeout");
        check(!r.rendered(1, 5000), "unchanged counter not new frame");
        check(!r.frameCounterStalled(5199), "stall notice not early");
        check(r.frameCounterStalled(5200), "stale frame counter notice");
        check(!r.rendered(2, 5300), "subsequent frame not another first frame");
        check(!r.frameCounterStalled(5400), "new frame clears stale notice");
        r.rendered(1, 10000);
        check(r.frameCounterStalled(10300), "regressed counter does not fake recovery");
        r.stop();
        check(!r.rendered(3, 11000), "late frames ignored after stop");
        check(!r.firstFrameTimedOut(999999) && !r.frameCounterStalled(999999), "stop suppresses all timers");
        r = new VideoReadiness();
        check(r.rendered(3, 100), "frame callback can precede connected callback");
        r.connected(200);
        check(!r.firstFrameTimedOut(999999), "late handshake cannot undo first frame");
        System.out.println("VideoReadinessTest: " + checks + " checks passed");
    }
}
