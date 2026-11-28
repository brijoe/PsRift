export const LANGUAGES = Object.freeze({ ZH: 'zh-CN', EN: 'en' });

const messages = {
  'zh-CN': {
    home: '坐下来，继续玩。', connect: '唤醒并连接', connecting: '正在连接 {console}',
    connected: '已连接', cancelled: '已取消连接', stream: '串流中',
    quickPanel: '串流快捷面板', disconnect: '只断开串流', rest: '断开并让 PS5 待机',
    retry: '再试一次', back: '返回', select: '确认',
    noResponse: '没等到主机回应。', simulation: '演示状态，尚未连接真实主机。',
    touchpad: '触摸板', psButton: 'PS 键', picture: '画质',
  },
  en: {
    home: 'Settle in. Pick up where you left off.', connect: 'Wake & connect', connecting: 'Connecting to {console}',
    connected: 'Connected', cancelled: 'Connection cancelled', stream: 'Streaming',
    quickPanel: 'Quick panel', disconnect: 'Disconnect only', rest: 'Disconnect & rest PS5',
    retry: 'Try again', back: 'Back', select: 'Select',
    noResponse: 'Your console did not respond.', simulation: 'Demo state. No real console is connected.',
    touchpad: 'Touchpad', psButton: 'PS button', picture: 'Picture',
  },
};

export function normalizeLanguage(value) {
  return String(value).toLowerCase().startsWith('zh') ? LANGUAGES.ZH : LANGUAGES.EN;
}

export function createTranslator(language = LANGUAGES.EN) {
  const lang = normalizeLanguage(language) === LANGUAGES.ZH ? LANGUAGES.ZH : LANGUAGES.EN;
  return (key, params = {}) => {
    const text = messages[lang][key] ?? messages.en[key] ?? key;
    return text.replace(/\{(\w+)\}/g, (_, name) => String(params[name] ?? `{${name}}`));
  };
}

export function supportedLanguages() {
  return [LANGUAGES.ZH, LANGUAGES.EN];
}
