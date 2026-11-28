import test from 'node:test';
import assert from 'node:assert/strict';
import { ACTIONS, STATES, createInitialState, createStore, reduce } from '../src/state-machine.js';
import { createTranslator } from '../src/i18n.js';
import { BUTTONS, createInputTranslator } from '../src/input.js';

test('shared bilingual copy resolves and interpolates', () => {
  assert.equal(createTranslator('zh-CN')('connecting', { console: '客厅 PS5' }), '正在连接 客厅 PS5');
  assert.equal(createTranslator('en')('connecting', { console: 'Living room PS5' }), 'Connecting to Living room PS5');
});

test('connection cancellation invalidates the current generation', () => {
  const initial = createInitialState();
  const started = reduce(initial, { type: ACTIONS.CONNECT });
  assert.equal(started.state.state, STATES.CONNECTING);
  const cancelled = reduce(started.state, { type: ACTIONS.CANCEL });
  assert.equal(cancelled.state.state, STATES.ENDED);
  assert.equal(cancelled.state.inputLocked, false);
  assert.ok(cancelled.state.generation > started.state.generation);
  assert.equal(reduce(cancelled.state, { type: ACTIONS.OPEN_PANEL }).error !== undefined, true);
});

test('streaming panel neutralizes current input before opening', () => {
  const result = reduce(createInitialState({ state: STATES.STREAMING }), { type: ACTIONS.OPEN_PANEL });
  assert.equal(result.state.panel, 'quick');
  assert.deepEqual(result.effect, { type: 'neutralize-input' });
});

test('options plus options opens the panel without leaking the first press', async () => {
  const actions = [];
  const gameInputs = [];
  const input = createInputTranslator({ onAction: x => actions.push(x), onGameInput: x => gameInputs.push(x) });
  input.press(BUTTONS.OPTIONS);
  input.press(BUTTONS.OPTIONS);
  assert.deepEqual(actions, [{ type: 'open-panel' }]);
  assert.deepEqual(gameInputs, []);
  input.release(BUTTONS.OPTIONS);
  assert.deepEqual(gameInputs, [{ button: BUTTONS.OPTIONS, phase: 'released' }]);
});

test('single options press is forwarded after the ambiguity window', async () => {
  const gameInputs = [];
  const input = createInputTranslator({ onAction: () => {}, onGameInput: x => gameInputs.push(x) });
  input.press(BUTTONS.OPTIONS);
  await new Promise(resolve => setTimeout(resolve, 90));
  assert.deepEqual(gameInputs, [{ button: BUTTONS.OPTIONS, phase: 'pressed' }]);
});

 test('store notifies platform integration with effects', () => {
  const events = [];
  const store = createStore(createInitialState(), (state, effect, action) => events.push({ state, effect, action }));
  store.dispatch({ type: ACTIONS.CONNECT });
  assert.equal(events.length, 1);
  assert.equal(events[0].effect.type, 'start-session');
  assert.equal(events[0].state.state, STATES.CONNECTING);
});
