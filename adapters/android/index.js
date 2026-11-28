import { createPlatformPort } from '../../core/src/session-port.js';

// Contract only. The native application does not yet implement this streaming bridge.
export function createAndroidAdapter({ nativeBridge, onEvent }) {
  for (const method of ['connect', 'disconnect', 'sendControllerEvent', 'neutralizeInput', 'setEventHandler', 'dispose']) {
    if (typeof nativeBridge?.[method] !== 'function') throw new TypeError(`Android bridge is missing ${method}`);
  }
  nativeBridge.setEventHandler(onEvent);
  return createPlatformPort({
    platform: 'android', simulation: false,
    connect: request => nativeBridge.connect(request),
    disconnect: request => nativeBridge.disconnect(request),
    sendInput: event => nativeBridge.sendControllerEvent(event),
    neutralizeInput: () => nativeBridge.neutralizeInput(),
    dispose: () => { nativeBridge.setEventHandler(null); nativeBridge.dispose(); },
  });
}
