import { createPlatformPort } from '../../core/src/session-port.js';

// Contract only. Native decoding and rendering stay in the platform process.
export function createSteamOsAdapter({ nativeBridge, onEvent }) {
  for (const method of ['connect', 'disconnect', 'sendControllerEvent', 'neutralizeInput', 'setEventHandler', 'dispose']) {
    if (typeof nativeBridge?.[method] !== 'function') throw new TypeError(`SteamOS bridge is missing ${method}`);
  }
  nativeBridge.setEventHandler(onEvent);
  return createPlatformPort({
    platform: 'steamos', simulation: false,
    connect: request => nativeBridge.connect(request),
    disconnect: request => nativeBridge.disconnect(request),
    sendInput: event => nativeBridge.sendControllerEvent(event),
    neutralizeInput: () => nativeBridge.neutralizeInput(),
    dispose: () => { nativeBridge.setEventHandler(null); nativeBridge.dispose(); },
  });
}
