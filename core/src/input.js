export const BUTTONS = Object.freeze({
  CROSS: 'cross', CIRCLE: 'circle', SQUARE: 'square', TRIANGLE: 'triangle',
  UP: 'dpad-up', DOWN: 'dpad-down', LEFT: 'dpad-left', RIGHT: 'dpad-right',
  L1: 'l1', R1: 'r1', L2: 'l2', R2: 'r2', L3: 'l3', R3: 'r3',
  OPTIONS: 'options', CREATE: 'create', PS: 'ps', TOUCHPAD: 'touchpad',
});

/**
 * Input contract:
 * - OPTIONS + CREATE, in either order while both are held within 70ms, opens
 *   the panel once. This chord/window is a candidate design, not a final UX
 *   binding. Only these two keys are delayed; auto-repeat presses are ignored.
 * - A single key released during the window emits pressed then released
 *   immediately. A held key emits pressed on expiry, then released on key-up.
 * - PS emits onAction({ type: 'ps-button', phase }) for BOTH phases. Consumers
 *   must forward the phase, not treat release as another UI activation.
 * - TOUCHPAD is a mode-entry UI action, once per physical press. Its release
 *   is consumed; it is not a touchpad-click/controller-state binding.
 * - flush/reset cancel pending keys, release forwarded keys, and clear physical
 *   tracking. A subsequent physical release is ignored. dispose does the same
 *   permanently; all later methods are no-ops. Call reset on focus/device loss.
 * - setTimer(callback, delayMs) / clearTimer(handle) follow timeout semantics.
 */
export function createInputTranslator({
  onAction,
  onGameInput = () => {},
  setTimer = setTimeout,
  clearTimer = clearTimeout,
}) {
  const held = new Set();
  const forwarded = new Set();
  const chordButtons = new Set([BUTTONS.OPTIONS, BUTTONS.CREATE]);
  let pending = null;
  let disposed = false;

  function emit(button, phase) {
    if (button === BUTTONS.PS) onAction({ type: 'ps-button', phase });
    else onGameInput({ button, phase });
  }

  function forwardPress(button) {
    forwarded.add(button);
    emit(button, 'pressed');
  }

  function cancelPending() {
    if (!pending) return;
    const previous = pending;
    pending = null;
    clearTimer(previous.timer);
  }

  function press(button) {
    if (disposed || held.has(button)) return;
    held.add(button);
    if (button === BUTTONS.TOUCHPAD) {
      onAction({ type: 'touchpad', phase: 'pressed' });
      return;
    }
    if (!chordButtons.has(button)) {
      forwardPress(button);
      return;
    }
    if (pending && pending.button !== button) {
      cancelPending();
      onAction({ type: 'open-panel' });
      return;
    }
    // Once a chord member has already been sent, preserve normal overlapping
    // game input. Do not convert that long-held key into a late UI chord.
    if ([...chordButtons].some(key => forwarded.has(key))) {
      forwardPress(button);
      return;
    }
    const candidate = { button, timer: null };
    pending = candidate;
    candidate.timer = setTimer(() => {
      if (disposed || pending !== candidate) return;
      pending = null;
      if (held.has(button)) forwardPress(button);
    }, 70);
  }

  function release(button) {
    if (disposed || !held.delete(button)) return;
    if (pending?.button === button) {
      cancelPending();
      forwardPress(button);
    }
    if (forwarded.delete(button)) emit(button, 'released');
  }

  function reset() {
    if (disposed) return;
    cancelPending();
    held.clear();
    const releases = [...forwarded];
    forwarded.clear();
    for (const button of releases) emit(button, 'released');
  }

  function dispose() {
    if (disposed) return;
    reset();
    disposed = true;
  }

  return { press, release, flush: reset, reset, dispose };
}
