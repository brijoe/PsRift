import test from 'node:test';
import assert from 'node:assert/strict';
import { BUTTONS, createInputTranslator } from '../src/input.js';

function createClock() {
  let now = 0;
  let nextId = 0;
  const timers = new Map();
  return {
    setTimer(callback, delay) {
      const id = nextId++;
      timers.set(id, { callback, at: now + delay });
      return id;
    },
    clearTimer(id) { timers.delete(id); },
    advance(ms) {
      const end = now + ms;
      while (true) {
        const due = [...timers].filter(([, entry]) => entry.at <= end)
          .sort((a, b) => a[1].at - b[1].at || a[0] - b[0])[0];
        if (!due) break;
        const [id, entry] = due;
        now = entry.at;
        timers.delete(id);
        entry.callback();
      }
      now = end;
    },
    get size() { return timers.size; },
  };
}

function fixture() {
  const clock = createClock();
  const actions = [];
  const game = [];
  const input = createInputTranslator({
    onAction: event => actions.push(event),
    onGameInput: event => game.push(event),
    setTimer: clock.setTimer,
    clearTimer: clock.clearTimer,
  });
  return { clock, actions, game, input };
}
const down = button => ({ button, phase: 'pressed' });
const up = button => ({ button, phase: 'released' });

for (const [first, second] of [
  [BUTTONS.OPTIONS, BUTTONS.CREATE],
  [BUTTONS.CREATE, BUTTONS.OPTIONS],
]) {
  test(`chord ${first} + ${second} within window is consumed in either release order`, () => {
    for (const reverseRelease of [false, true]) {
      const { input, clock, actions, game } = fixture();
      input.press(first);
      clock.advance(69);
      input.press(second);
      assert.deepEqual(actions, [{ type: 'open-panel' }]);
      input.press(first);
      input.press(second);
      const releases = reverseRelease ? [second, first] : [first, second];
      releases.forEach(input.release);
      clock.advance(1000);
      assert.deepEqual(actions, [{ type: 'open-panel' }]);
      assert.deepEqual(game, []);
      assert.equal(clock.size, 0);
    }
  });

  test(`${first} short tap forwards complete lifecycle without delayed replay`, () => {
    const { input, clock, actions, game } = fixture();
    input.press(first);
    clock.advance(15);
    input.release(first);
    assert.deepEqual(game, [down(first), up(first)]);
    clock.advance(1000);
    assert.deepEqual(game, [down(first), up(first)]);
    assert.deepEqual(actions, []);
    assert.equal(clock.size, 0);
  });

  test(`${first} held to window boundary then ${second} is normal overlapping input`, () => {
    const { input, clock, actions, game } = fixture();
    input.press(first);
    clock.advance(69);
    assert.deepEqual(game, []);
    clock.advance(1);
    assert.deepEqual(game, [down(first)]);
    input.press(second);
    input.release(first);
    input.release(second);
    assert.deepEqual(game, [down(first), down(second), up(first), up(second)]);
    assert.deepEqual(actions, []);
  });
}

test('repeated press is ignored for pending, forwarded, and ordinary keys', () => {
  const { input, clock, actions, game } = fixture();
  input.press(BUTTONS.OPTIONS);
  input.press(BUTTONS.OPTIONS);
  clock.advance(70);
  input.press(BUTTONS.OPTIONS);
  input.press(BUTTONS.CROSS);
  input.press(BUTTONS.CROSS);
  input.release(BUTTONS.CROSS);
  input.release(BUTTONS.CROSS);
  input.release(BUTTONS.OPTIONS);
  assert.deepEqual(game, [down(BUTTONS.OPTIONS), down(BUTTONS.CROSS), up(BUTTONS.CROSS), up(BUTTONS.OPTIONS)]);
  assert.deepEqual(actions, []);
});

test('unrelated keys are immediate and do not break pending chord', () => {
  const { input, clock, actions, game } = fixture();
  input.press(BUTTONS.OPTIONS);
  input.press(BUTTONS.L1);
  assert.deepEqual(game, [down(BUTTONS.L1)]);
  clock.advance(20);
  input.press(BUTTONS.CREATE);
  input.release(BUTTONS.L1);
  input.release(BUTTONS.OPTIONS);
  input.release(BUTTONS.CREATE);
  assert.deepEqual(game, [down(BUTTONS.L1), up(BUTTONS.L1)]);
  assert.deepEqual(actions, [{ type: 'open-panel' }]);
});

test('non-overlapping taps do not form a chord even inside 70ms', () => {
  const { input, clock, actions, game } = fixture();
  input.press(BUTTONS.OPTIONS);
  clock.advance(5);
  input.release(BUTTONS.OPTIONS);
  input.press(BUTTONS.CREATE);
  clock.advance(5);
  input.release(BUTTONS.CREATE);
  assert.deepEqual(actions, []);
  assert.deepEqual(game, [down(BUTTONS.OPTIONS), up(BUTTONS.OPTIONS), down(BUTTONS.CREATE), up(BUTTONS.CREATE)]);
});

test('long hold emits once, duplicate release and orphan release are ignored', () => {
  const { input, clock, actions, game } = fixture();
  input.release(BUTTONS.CROSS);
  input.press(BUTTONS.CREATE);
  clock.advance(10000);
  input.press(BUTTONS.CREATE);
  assert.deepEqual(game, [down(BUTTONS.CREATE)]);
  input.release(BUTTONS.CREATE);
  input.release(BUTTONS.CREATE);
  assert.deepEqual(game, [down(BUTTONS.CREATE), up(BUTTONS.CREATE)]);
  assert.deepEqual(actions, []);
});

test('release and repress after a consumed chord starts a fresh key lifecycle', () => {
  const { input, clock, actions, game } = fixture();
  input.press(BUTTONS.OPTIONS);
  input.press(BUTTONS.CREATE);
  input.release(BUTTONS.OPTIONS);
  input.press(BUTTONS.OPTIONS);
  clock.advance(70);
  input.release(BUTTONS.CREATE);
  input.release(BUTTONS.OPTIONS);
  assert.deepEqual(actions, [{ type: 'open-panel' }]);
  assert.deepEqual(game, [down(BUTTONS.OPTIONS), up(BUTTONS.OPTIONS)]);
});

for (const method of ['flush', 'reset']) {
  test(`${method} cancels pending and releases forwarded game and PS keys exactly once`, () => {
    const { input, clock, actions, game } = fixture();
    input.press(BUTTONS.CROSS);
    input.press(BUTTONS.PS);
    input.press(BUTTONS.OPTIONS);
    input[method]();
    assert.equal(clock.size, 0);
    assert.deepEqual(game, [down(BUTTONS.CROSS), up(BUTTONS.CROSS)]);
    assert.deepEqual(actions, [
      { type: 'ps-button', phase: 'pressed' },
      { type: 'ps-button', phase: 'released' },
    ]);
    input.release(BUTTONS.OPTIONS);
    input.release(BUTTONS.CROSS);
    input.release(BUTTONS.PS);
    clock.advance(1000);
    input[method]();
    assert.equal(game.length, 2);
    assert.equal(actions.length, 2);
    input.press(BUTTONS.OPTIONS);
    input.release(BUTTONS.OPTIONS);
    assert.deepEqual(game.slice(2), [down(BUTTONS.OPTIONS), up(BUTTONS.OPTIONS)]);
  });

  test(`${method} releases delayed forwarded chord key, not a phantom press`, () => {
    const { input, clock, game } = fixture();
    input.press(BUTTONS.OPTIONS);
    clock.advance(70);
    input[method]();
    clock.advance(100);
    assert.deepEqual(game, [down(BUTTONS.OPTIONS), up(BUTTONS.OPTIONS)]);
  });
}

test('PS action has both phases; touchpad mode only activates on a fresh down', () => {
  const { input, actions, game } = fixture();
  input.press(BUTTONS.PS);
  input.press(BUTTONS.PS);
  input.release(BUTTONS.PS);
  input.release(BUTTONS.PS);
  input.press(BUTTONS.TOUCHPAD);
  input.press(BUTTONS.TOUCHPAD);
  input.release(BUTTONS.TOUCHPAD);
  input.release(BUTTONS.TOUCHPAD);
  input.press(BUTTONS.TOUCHPAD);
  input.reset();
  assert.deepEqual(actions, [
    { type: 'ps-button', phase: 'pressed' },
    { type: 'ps-button', phase: 'released' },
    { type: 'touchpad', phase: 'pressed' },
    { type: 'touchpad', phase: 'pressed' },
  ]);
  assert.deepEqual(game, []);
});

test('dispose releases forwarded inputs, cancels pending inputs and is permanent', () => {
  const { input, clock, actions, game } = fixture();
  input.press(BUTTONS.R1);
  input.press(BUTTONS.PS);
  input.press(BUTTONS.CREATE);
  input.dispose();
  input.dispose();
  input.reset();
  input.flush();
  input.press(BUTTONS.CROSS);
  input.press(BUTTONS.TOUCHPAD);
  input.release(BUTTONS.R1);
  input.release(BUTTONS.PS);
  clock.advance(10000);
  assert.deepEqual(game, [down(BUTTONS.R1), up(BUTTONS.R1)]);
  assert.deepEqual(actions, [
    { type: 'ps-button', phase: 'pressed' },
    { type: 'ps-button', phase: 'released' },
  ]);
  assert.equal(clock.size, 0);
});

test('cancelled timer callback cannot replay inputs after reset or a new candidate', () => {
  const callbacks = [];
  const game = [];
  const input = createInputTranslator({
    onAction: () => {}, onGameInput: event => game.push(event),
    setTimer: callback => { callbacks.push(callback); return callbacks.length; },
    clearTimer: () => {},
  });
  input.press(BUTTONS.OPTIONS);
  input.reset();
  input.press(BUTTONS.CREATE);
  callbacks[0]();
  assert.deepEqual(game, []);
  callbacks[1]();
  input.release(BUTTONS.CREATE);
  assert.deepEqual(game, [down(BUTTONS.CREATE), up(BUTTONS.CREATE)]);
});
