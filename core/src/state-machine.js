export const STATES = Object.freeze({
  HOME: 'home', CONNECTING: 'connecting', STREAMING: 'streaming', ENDED: 'ended',
});

export const ACTIONS = Object.freeze({
  CONNECT: 'connect', CANCEL: 'cancel', OPEN_PANEL: 'open-panel', CLOSE_PANEL: 'close-panel',
  OPEN_END: 'open-end', DISCONNECT: 'disconnect', REST: 'rest', RETRY: 'retry',
  SET_LANGUAGE: 'set-language', SET_PICTURE: 'set-picture', PS_BUTTON: 'ps-button',
  TOUCHPAD: 'touchpad', FOCUS: 'focus',
});

const transitions = {
  [STATES.HOME]: new Set([ACTIONS.CONNECT, ACTIONS.FOCUS, ACTIONS.SET_LANGUAGE]),
  [STATES.CONNECTING]: new Set([ACTIONS.CANCEL, ACTIONS.RETRY, ACTIONS.SET_LANGUAGE]),
  [STATES.STREAMING]: new Set([ACTIONS.OPEN_PANEL, ACTIONS.OPEN_END, ACTIONS.PS_BUTTON, ACTIONS.TOUCHPAD, ACTIONS.SET_LANGUAGE]),
  [STATES.ENDED]: new Set([ACTIONS.RETRY, ACTIONS.FOCUS, ACTIONS.SET_LANGUAGE]),
};

export function createInitialState(overrides = {}) {
  return {
    state: STATES.HOME,
    panel: null,
    consoleId: 'living-room-ps5',
    consoleName: 'Living room PS5',
    language: 'en',
    picture: 'balanced',
    simulation: true,
    inputLocked: false,
    generation: 0,
    ...overrides,
  };
}

function assertAction(state, action) {
  if (!transitions[state.state]?.has(action.type)) {
    return { ok: false, reason: `action ${action.type} is not valid in ${state.state}` };
  }
  return { ok: true };
}

export function reduce(state, action) {
  const checked = assertAction(state, action);
  if (!checked.ok) return { state, effect: null, error: checked.reason };
  switch (action.type) {
    case ACTIONS.CONNECT: {
      const generation = state.generation + 1;
      return { state: { ...state, state: STATES.CONNECTING, panel: null, inputLocked: true, generation }, effect: { type: 'start-session', generation } };
    }
    case ACTIONS.CANCEL: {
      const generation = state.generation + 1;
      return { state: { ...state, state: STATES.ENDED, inputLocked: false, generation }, effect: { type: 'cancel-session', generation } };
    }
    case ACTIONS.RETRY:
      return reduce({ ...state, state: STATES.HOME }, { type: ACTIONS.CONNECT });
    case ACTIONS.OPEN_PANEL:
      return { state: { ...state, panel: 'quick' }, effect: { type: 'neutralize-input' } };
    case ACTIONS.CLOSE_PANEL:
      return { state: { ...state, panel: null }, effect: null };
    case ACTIONS.OPEN_END:
      return { state: { ...state, panel: 'end' }, effect: { type: 'neutralize-input' } };
    case ACTIONS.DISCONNECT: {
      const generation = state.generation + 1;
      return { state: { ...state, state: STATES.ENDED, panel: null, inputLocked: false, generation }, effect: { type: 'disconnect', rest: false } };
    }
    case ACTIONS.REST: {
      const generation = state.generation + 1;
      return { state: { ...state, state: STATES.ENDED, panel: null, inputLocked: false, generation }, effect: { type: 'disconnect', rest: true } };
    }
    case ACTIONS.SET_LANGUAGE:
      return { state: { ...state, language: action.language }, effect: null };
    case ACTIONS.SET_PICTURE:
      return { state: { ...state, picture: action.picture }, effect: { type: 'picture-preference-changed', picture: action.picture } };
    case ACTIONS.PS_BUTTON:
      return { state, effect: { type: 'send-controller-event', event: 'ps-button' } };
    case ACTIONS.TOUCHPAD:
      return { state: { ...state, panel: 'touchpad' }, effect: { type: 'neutralize-input' } };
    case ACTIONS.FOCUS:
      return { state, effect: { type: 'focus-primary-action' } };
    default:
      return { state, effect: null };
  }
}

export function createStore(initial = createInitialState(), onChange = () => {}) {
  let current = initial;
  return {
    getState: () => current,
    dispatch(action) {
      const result = reduce(current, action);
      if (result.error) return result;
      current = result.state;
      onChange(current, result.effect, action);
      return result;
    },
  };
}
