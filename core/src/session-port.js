export class SimulatedSession {
  constructor({ onEvent = () => {}, delayMs = 220 } = {}) {
    this.onEvent = onEvent;
    this.delayMs = delayMs;
    this.timer = null;
    this.generation = 0;
  }

  start(generation = ++this.generation) {
    this.stop();
    this.generation = generation;
    this.onEvent({ type: 'connecting', generation });
    this.timer = setTimeout(() => {
      if (generation !== this.generation) return;
      this.onEvent({ type: 'streaming', generation });
    }, this.delayMs);
  }

  stop() {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
  }
}

export function createPlatformPort({ connect, disconnect, rest, sendInput, neutralizeInput }) {
  return Object.freeze({ connect, disconnect, rest, sendInput, neutralizeInput });
}
