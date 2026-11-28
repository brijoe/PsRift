import io.github.brijoe.psrift.SessionModel;
import io.github.brijoe.psrift.SessionModel.ErrorCode;
import io.github.brijoe.psrift.SessionModel.Panel;
import io.github.brijoe.psrift.SessionModel.Picture;
import io.github.brijoe.psrift.SessionModel.State;
import io.github.brijoe.psrift.SessionModel.StopRequest;

/** Run with javac -d <temp> SessionModel.java SessionModelTest.java; java -ea -cp <temp> SessionModelTest. */
public final class SessionModelTest {
    private static int checks;

    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }

    private static SessionModel streaming() {
        SessionModel model = new SessionModel();
        check(model.start(), "start accepted");
        check(model.simulateStage(model.getGeneration(), 3), "stage 3 accepted");
        check(model.simulateConnected(model.getGeneration()), "completion accepted");
        return model;
    }

    private static void testCancelAndStaleEvents() {
        SessionModel model = new SessionModel();
        check(model.getState() == State.IDLE && model.isInputLocked(), "initial safe state");
        check(model.start() && model.getGeneration() == 1, "first generation");
        long first = model.getGeneration();
        check(!model.start() && model.getGeneration() == first, "duplicate start rejected");
        StopRequest stop = model.cancel();
        check(stop != null && !stop.rest && stop.generation > first, "cancel invalidates callbacks");
        check(model.getState() == State.STOPPING && model.isInputLocked(), "cancel remains stopping");
        check(!model.simulateStage(first, 3) && !model.simulateConnected(first), "old connection ignored");
        check(!model.simulateStopped(first), "wrong stop generation ignored");
        check(!model.start() && model.cancel() == null, "no duplicate starts or cancels while stopping");
        check(model.simulateStopped(stop.generation) && model.getState() == State.ENDED, "stop acknowledged");
        check(!model.simulateStopped(stop.generation), "duplicate stop ignored");
        check(model.start() && model.getGeneration() > stop.generation, "restart increments generation");
        check(!model.simulateStage(first, 3) && !model.simulateStopped(stop.generation), "old events after restart ignored");
    }

    private static void testStagesAndErrors() {
        SessionModel model = new SessionModel();
        check(!model.simulateStage(0, 1), "idle stage rejected");
        check(model.start(), "start stages");
        long generation = model.getGeneration();
        check(!model.simulateConnected(generation), "cannot finish before stage 3");
        check(!model.simulateStage(generation, -1) && !model.simulateStage(generation, 4), "stage bounds");
        for (int i = 0; i <= 3; i++) check(model.simulateStage(generation, i), "monotonic stage " + i);
        check(model.simulateStage(generation, 3), "duplicate stage idempotent");
        check(!model.simulateStage(generation, 2) && model.getStage() == 3, "stage cannot regress");
        check(!model.simulateConnected(generation + 1), "future generation rejected");
        check(model.simulateConnected(generation) && !model.isInputLocked(), "streaming unlocks input");
        check(!model.simulateStage(generation, 3) && !model.simulateConnected(generation), "connecting callbacks after streaming rejected");
        check(!model.simulateError(generation, null) && !model.simulateError(generation, ErrorCode.NONE), "invalid errors rejected");
        check(!model.simulateError(generation - 1, ErrorCode.TIMEOUT), "stale error rejected");
        check(model.simulateError(generation, ErrorCode.DECODE_FAILED), "safe error accepted");
        check(model.getState() == State.ERROR && model.getErrorCode() == ErrorCode.DECODE_FAILED && model.isInputLocked(), "error safe state");
        check(model.start() && model.getErrorCode() == ErrorCode.NONE, "retry resets error");
    }

    private static void testPanelHierarchyAndPicture() {
        SessionModel model = streaming();
        long generation = model.getGeneration();
        check(!model.openEnd() && !model.openTouchpad() && !model.openPicture(), "children require quick panel");
        check(!model.back() && model.openQuick(), "open quick");
        check(model.getPanel() == Panel.QUICK && model.isInputLocked(), "panel locks game input");
        check(!model.openQuick(), "duplicate panel rejected");
        check(model.openTouchpad() && model.getPanel() == Panel.TOUCHPAD, "touchpad entry");
        check(!model.openPicture() && model.back() && model.getPanel() == Panel.QUICK, "touchpad back");
        check(model.openPicture() && model.getPanel() == Panel.PICTURE, "picture entry");
        check(model.setPicture(Picture.SHARP) && model.getPicture() == Picture.SHARP, "picture preference");
        check(!model.setPicture(null) && model.getGeneration() == generation, "picture does not reconnect");
        check(model.back() && model.openEnd() && model.back() && model.getPanel() == Panel.QUICK, "end back to quick");
        check(model.back() && model.getPanel() == Panel.NONE && !model.isInputLocked(), "quick back to stream");
        check(model.openQuick() && model.openPicture() && model.resumeStream(), "explicit resume closes nested panels");
        check(!model.resumeStream() && !model.isInputLocked(), "resume idempotent rejection");
    }

    private static void testRestAndDisconnect() {
        SessionModel model = streaming();
        check(model.disconnect() == null && model.confirmRest() == null && !model.requestRest(), "no direct stopping or rest");
        check(model.openQuick() && !model.requestRest(), "rest requires end panel");
        check(model.openEnd() && model.requestRest(), "rest opens confirmation");
        check(model.getState() == State.STREAMING && model.getPanel() == Panel.REST_CONFIRM, "request does not stop");
        check(model.disconnect() == null && !model.requestRest(), "confirmation does not permit unconfirmed actions");
        check(model.back() && model.getPanel() == Panel.END, "cancel confirmation");
        StopRequest disconnect = model.disconnect();
        check(disconnect != null && !disconnect.rest && model.isInputLocked(), "disconnect requests no rest");
        check(model.simulateStopped(disconnect.generation), "disconnect acknowledged");
        check(model.start(), "restart for rest");
        long generation = model.getGeneration();
        check(model.simulateStage(generation, 3) && model.simulateConnected(generation), "new stream");
        check(model.openQuick() && model.openEnd() && model.requestRest(), "new confirmation");
        StopRequest rest = model.confirmRest();
        check(rest != null && rest.rest && rest.generation > generation, "confirmed rest request");
        check(model.getState() == State.STOPPING && model.confirmRest() == null, "duplicate confirmation rejected");
        check(model.simulateStopped(rest.generation) && model.getState() == State.ENDED, "simulation stop acknowledgment only");
    }

    private static void testPauseAndDispose() {
        SessionModel model = new SessionModel();
        check(model.pause() == null, "idle pause harmless");
        check(model.start(), "start before pause");
        long generation = model.getGeneration();
        StopRequest pause = model.pause();
        check(pause != null && !pause.rest && model.isInputLocked(), "connection pause requests safe stop");
        check(!model.simulateConnected(generation) && !model.simulateStage(generation, 3), "paused callbacks rejected");
        check(model.simulateStopped(pause.generation), "pause stop confirmed");
        model = streaming();
        check(model.openQuick() && model.openEnd() && model.requestRest(), "prepare pending rest");
        StopRequest rest = model.confirmRest();
        StopRequest pausedStop = model.pause();
        check(pausedStop != null && !pausedStop.rest && pausedStop.generation > rest.generation, "pause invalidates pending rest callback");
        check(!model.simulateStopped(rest.generation) && model.simulateStopped(pausedStop.generation), "old stop acknowledgment rejected");
        model = streaming();
        generation = model.getGeneration();
        check(model.openQuick() && model.dispose(), "dispose active stream");
        check(model.isDisposed() && model.isInputLocked() && model.getPanel() == Panel.NONE, "disposed locks and clears panel");
        check(model.getGeneration() > generation && model.getState() == State.ENDED, "dispose invalidates session");
        check(!model.start() && !model.openQuick() && !model.openEnd() && !model.openPicture()
                && !model.openTouchpad() && !model.requestRest() && !model.resumeStream() && !model.back(), "disposed rejects UI actions");
        check(!model.setPicture(Picture.SMOOTH) && model.cancel() == null && model.pause() == null
                && model.disconnect() == null && model.confirmRest() == null && !model.dispose(), "disposed rejects mutations");
        check(!model.simulateConnected(generation) && !model.simulateStage(generation, 3)
                && !model.simulateError(model.getGeneration(), ErrorCode.UNKNOWN)
                && !model.simulateStopped(model.getGeneration()), "disposed rejects backend callbacks");
    }

    public static void main(String[] args) {
        testCancelAndStaleEvents();
        testStagesAndErrors();
        testPanelHierarchyAndPicture();
        testRestAndDisconnect();
        testPauseAndDispose();
        System.out.println("SessionModelTest: " + checks + " checks passed (offline simulation only)");
    }
}
