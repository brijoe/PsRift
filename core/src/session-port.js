// Simulation only: this port never opens a network connection or sends PS5 input.
export class SimulatedSession {
  constructor({ onEvent = () => {}, delayMs = 220, setTimer = (fn, delay) => setTimeout(fn, delay), clearTimer = timer => clearTimeout(timer) } = {}) {
    this.onEvent = onEvent;
    this.delayMs = delayMs;
    this.setTimer = setTimer;
    this.clearTimer = clearTimer;
    this.timer = null;
    this.runId = 0;
    this.simulation = true;
  }
  connect({ generation }) {
    this.stop();
    const runId = this.runId;
    const step = stage => {
      if (runId !== this.runId) return;
      this.onEvent({ type: 'progress', generation, stage });
      // A listener may synchronously cancel the session.
      if (runId !== this.runId) return;
      this.timer = this.setTimer(() => {
        if (runId !== this.runId) return;
        if (stage < 3) step(stage + 1);
        else { this.timer = null; this.onEvent({ type: 'streaming', generation }); }
      }, this.delayMs);
    };
    step(0);
  }
  disconnect({ generation }) {
    this.stop();
    this.onEvent({ type: 'ended', generation });
  }
  sendInput() { /* Explicit no-op: no real controller output. */ }
  neutralizeInput() { /* No held hardware input exists in this simulation. */ }
  stop() {
    this.runId += 1;
    if (this.timer !== null) this.clearTimer(this.timer);
    this.timer = null;
  }
  dispose() { this.stop(); }
}

export function createPlatformPort(implementation) {
  for (const name of ['connect', 'disconnect', 'sendInput', 'neutralizeInput', 'dispose']) {
    if (typeof implementation?.[name] !== 'function') throw new TypeError(`Missing session port method: ${name}`);
  }
  if (typeof implementation.simulation !== 'boolean') throw new TypeError('Session port must declare simulation');
  return implementation;
}
