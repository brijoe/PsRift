export const BUTTONS = Object.freeze({
  CROSS: 'cross', CIRCLE: 'circle', SQUARE: 'square', TRIANGLE: 'triangle',
  UP: 'dpad-up', DOWN: 'dpad-down', LEFT: 'dpad-left', RIGHT: 'dpad-right',
  L1: 'l1', R1: 'r1', L2: 'l2', R2: 'r2', L3: 'l3', R3: 'r3',
  OPTIONS: 'options', CREATE: 'create', PS: 'ps', TOUCHPAD: 'touchpad',
});

export function createInputTranslator({ onAction, onGameInput = () => {} }) {
  let combination = null;
  let timer = null;
  const delayMs = 70;

  function emit(button, phase = 'pressed') {
    if (button === BUTTONS.PS) return onAction({ type: 'ps-button', phase });
    if (button === BUTTONS.TOUCHPAD) return onAction({ type: 'touchpad', phase });
    onGameInput({ button, phase });
  }

  function press(button) {
    if (combination) {
      if (combination.button !== button) return emit(button);
      clearTimeout(timer);
      combination = null;
      return onAction({ type: 'open-panel' });
    }
    if (button === BUTTONS.OPTIONS) {
      combination = { button };
      timer = setTimeout(() => { const pending = combination; combination = null; emit(pending.button); }, delayMs);
      return;
    }
    emit(button);
  }

  function release(button) {
    if (combination?.button === button) return;
    emit(button, 'released');
  }

  function flush() {
    clearTimeout(timer);
    if (combination) emit(combination.button);
    combination = null;
  }

  return { press, release, flush };
}
