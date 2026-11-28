export function createAndroidAdapter({ nativeBridge }) {
  if (!nativeBridge) throw new TypeError('Android adapter requires a native bridge');
  return {
    platform: 'android',
    connect: (host) => nativeBridge.connect(host),
    disconnect: () => nativeBridge.disconnect({ rest: false }),
    rest: () => nativeBridge.disconnect({ rest: true }),
    sendInput: (event) => nativeBridge.sendControllerEvent(event),
    neutralizeInput: () => nativeBridge.neutralizeInput(),
    decode: (sample) => nativeBridge.decodeWithMediaCodec(sample),
  };
}
