import { ACTIONS, STATES, createInitialState, createStore } from './state-machine.js';
import { SimulatedSession, createPlatformPort } from './session-port.js';

// UI and platform code exchange actions/events, never video frames or credentials.
export function createSessionController({ initialState, onChange = () => {}, createSession = onEvent => new SimulatedSession({ onEvent }) } = {}) {
  let disposed = false;
  let session;
  let effects = [];
  let executing = false;
  const store = createStore(createInitialState(initialState), (state, effect, action) => {
    if (effect) effects.push({ effect, generation: state.generation });
    onChange(state, action);
  });
  function onEvent(event) {
    if (disposed) return;
    dispatch({ type: ACTIONS.SESSION_EVENT, event });
  }
  session = createPlatformPort(createSession(onEvent));
  // Backend identity, never UI overrides, decides the simulation flag.
  store.getState().simulation = session.simulation;
  function execute(effect) {
    switch (effect.type) {
      case 'start-session': return session.connect(effect);
      case 'disconnect':
        session.neutralizeInput();
        return session.disconnect(effect);
      case 'neutralize-input': return session.neutralizeInput();
      case 'send-controller-event': return session.sendInput({ button: effect.button, phase: effect.phase });
    }
  }
  function dispatch(action) {
    if (disposed) return { state: store.getState(), error: 'controller-disposed', effect: null };
    const next = store.dispatch(action);
    if (executing) return next;
    executing = true;
    try {
      while (effects.length) {
        const { effect, generation } = effects.shift();
        // A render subscriber may cancel before an effect has started.
        if (generation !== store.getState().generation) continue;
        try {
          const pending = execute(effect);
          if (pending && typeof pending.then === 'function') pending.catch(() => onEvent({ type: 'error', generation, code: 'backend' }));
        } catch {
          onEvent({ type: 'error', generation, code: 'backend' });
        }
      }
    } finally { executing = false; }
    return { ...next, state: store.getState() };
  }
  return {
    dispatch,
    getState: store.getState,
    sendInput(event) {
      const state = store.getState();
      if (disposed || state.state !== STATES.STREAMING || state.inputLocked) return false;
      try { session.sendInput(event); return true; }
      catch { onEvent({ type: 'error', generation: state.generation, code: 'backend' }); return false; }
    },
    dispose() {
      if (disposed) return;
      disposed = true;
      effects = [];
      try { session.neutralizeInput(); }
      finally { session.dispose(); }
    },
  };
}
