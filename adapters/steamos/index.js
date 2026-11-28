export function createSteamOsAdapter({ nativeBridge }) {
  if (!nativeBridge) throw new TypeError('SteamOS adapter requires a native bridge');
  return {
    platform: 'steamos',
    connect: (host) => nativeBridge.connect(host),
    disconnect: () => nativeBridge.disconnect({ rest: false }),
    rest: () => nativeBridge.disconnect({ rest: true }),
    sendInput: (event) => nativeBridge.sendControllerEvent(event),
    neutralizeInput: () => nativeBridge.neutralizeInput(),
    render: (frame) => nativeBridge.renderWithLibplacebo(frame),
  };
}
