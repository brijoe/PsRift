import { normalizeLanguage } from './i18n.js';

export const STATES = Object.freeze({ HOME: 'home', CONNECTING: 'connecting', STREAMING: 'streaming', STOPPING: 'stopping', ENDED: 'ended', ERROR: 'error' });
export const ACTIONS = Object.freeze({
  CONNECT: 'connect', CANCEL: 'cancel', RETRY: 'retry', SESSION_EVENT: 'session-event',
  OPEN_PANEL: 'open-panel', CLOSE_PANEL: 'close-panel', OPEN_END: 'open-end',
  REQUEST_REST: 'request-rest', CONFIRM_REST: 'confirm-rest', DISCONNECT: 'disconnect',
  SET_LANGUAGE: 'set-language', SET_PICTURE: 'set-picture', PS_BUTTON: 'ps-button',
  TOUCHPAD: 'touchpad', OPEN_PICTURE: 'open-picture', OPEN_HEALTH: 'open-health',
  BACK: 'back', RESET: 'reset', SUSPEND: 'suspend',
});
const idleStates = new Set([STATES.HOME, STATES.ENDED, STATES.ERROR]);
const panelParents = { 'rest-confirm': 'end', touchpad: 'quick', picture: 'quick', health: 'quick' };
export function createInitialState(overrides = {}) {
  return { state: STATES.HOME, panel: null, consoleId: 'living-room-ps5', consoleName: 'Living room PS5', language: 'en', picture: 'balanced', simulation: true, inputLocked: true, generation: 0, stage: 0, error: null, ...overrides };
}
const result = (state, effect = null) => ({ state, effect });
const invalid = (state, reason) => ({ state, effect: null, error: reason });
function stopSession(state, rest = false) {
  const generation = state.generation + 1;
  return result({ ...state, state: STATES.STOPPING, panel: null, inputLocked: true, generation }, { type: 'disconnect', generation, rest });
}
export function reduce(state, action) {
  if (!action || typeof action.type !== 'string') return invalid(state, 'invalid-action');
  switch (action.type) {
    case ACTIONS.SET_LANGUAGE:
      return result({ ...state, language: normalizeLanguage(action.language) });
    case ACTIONS.SET_PICTURE:
      if (!['smooth', 'balanced', 'sharp'].includes(action.picture)) return invalid(state, 'invalid-picture');
      return result({ ...state, picture: action.picture });
    case ACTIONS.CONNECT:
    case ACTIONS.RETRY: {
      if (!idleStates.has(state.state)) return invalid(state, 'session-already-active');
      const generation = state.generation + 1;
      return result({ ...state, state: STATES.CONNECTING, panel: null, inputLocked: true, error: null, stage: 0, generation }, { type: 'start-session', generation, consoleId: state.consoleId, picture: state.picture });
    }
    case ACTIONS.SESSION_EVENT: {
      const event = action.event;
      if (!event || event.generation !== state.generation) return result(state);
      if (event.type === 'progress' && state.state === STATES.CONNECTING) {
        if (!Number.isInteger(event.stage) || event.stage < state.stage || event.stage > 3) return result(state);
        return result({ ...state, stage: event.stage });
      }
      if (event.type === 'streaming' && state.state === STATES.CONNECTING) return result({ ...state, state: STATES.STREAMING, stage: 4, inputLocked: false });
      if (event.type === 'ended' && [STATES.STOPPING, STATES.STREAMING, STATES.CONNECTING].includes(state.state)) return result({ ...state, state: STATES.ENDED, panel: null, inputLocked: true }, { type: 'neutralize-input' });
      if (event.type === 'error' && [STATES.CONNECTING, STATES.STREAMING, STATES.STOPPING].includes(state.state)) {
        // Keep stable codes only. Never copy a backend response, URL or token into UI state.
        const code = ['timeout', 'network', 'unavailable', 'backend'].includes(event.code) ? event.code : 'backend';
        return result({ ...state, state: STATES.ERROR, panel: null, inputLocked: true, error: code }, { type: 'neutralize-input' });
      }
      return result(state);
    }
    case ACTIONS.CANCEL:
      return state.state === STATES.CONNECTING ? stopSession(state) : invalid(state, 'not-connecting');
    case ACTIONS.DISCONNECT:
      return state.state === STATES.STREAMING && state.panel === 'end' ? stopSession(state) : invalid(state, 'end-confirmation-required');
    case ACTIONS.REQUEST_REST:
      return state.state === STATES.STREAMING && state.panel === 'end' ? result({ ...state, panel: 'rest-confirm' }) : invalid(state, 'end-confirmation-required');
    case ACTIONS.CONFIRM_REST:
      return state.state === STATES.STREAMING && state.panel === 'rest-confirm' ? stopSession(state, true) : invalid(state, 'rest-confirmation-required');
    case ACTIONS.OPEN_PANEL:
    case ACTIONS.OPEN_END:
    case ACTIONS.TOUCHPAD:
    case ACTIONS.OPEN_PICTURE:
    case ACTIONS.OPEN_HEALTH: {
      if (state.state !== STATES.STREAMING) return invalid(state, 'not-streaming');
      const panel = { [ACTIONS.OPEN_PANEL]: 'quick', [ACTIONS.OPEN_END]: 'end', [ACTIONS.TOUCHPAD]: 'touchpad', [ACTIONS.OPEN_PICTURE]: 'picture', [ACTIONS.OPEN_HEALTH]: 'health' }[action.type];
      return result({ ...state, panel, inputLocked: true }, { type: 'neutralize-input' });
    }
    case ACTIONS.CLOSE_PANEL:
      return state.state === STATES.STREAMING ? result({ ...state, panel: null, inputLocked: false }) : invalid(state, 'not-streaming');
    case ACTIONS.BACK:
      if (state.state === STATES.CONNECTING) return reduce(state, { type: ACTIONS.CANCEL });
      if (state.state === STATES.STREAMING) {
        if (!state.panel) return reduce(state, { type: ACTIONS.OPEN_PANEL });
        const panel = panelParents[state.panel] || null;
        return result({ ...state, panel, inputLocked: panel !== null });
      }
      return result(state);
    case ACTIONS.PS_BUTTON:
      if (state.state !== STATES.STREAMING || !['quick', null].includes(state.panel)) return invalid(state, 'not-streaming');
      if (!['pressed', 'released', undefined].includes(action.phase)) return invalid(state, 'invalid-phase');
      return result(state, { type: 'send-controller-event', button: 'ps', phase: action.phase || 'tap' });
    case ACTIONS.SUSPEND:
      if ([STATES.CONNECTING, STATES.STREAMING].includes(state.state)) return stopSession(state);
      return result(state, { type: 'neutralize-input' });
    case ACTIONS.RESET:
      return idleStates.has(state.state) ? result({ ...state, state: STATES.HOME, error: null, panel: null, inputLocked: true }) : invalid(state, 'session-still-active');
    default:
      return invalid(state, 'unknown-action');
  }
}
export function createStore(initial = createInitialState(), onChange = () => {}) {
  let current = initial;
  return {
    getState: () => current,
    dispatch(action) {
      const next = reduce(current, action);
      if (next.error) return next;
      const previous = current;
      current = next.state;
      if (current !== previous || next.effect) onChange(current, next.effect, action);
      return next;
    },
  };
}
