"""ADB UI smoke test for an explicitly selected device; never pairs or scans a network.
Run: python3 android/scripts/smoke.py --serial DEVICE_SERIAL
Injected key events are not proof of physical gamepad/axis compatibility.
"""
import argparse
import re
import subprocess
import time
from pathlib import Path
from xml.etree import ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument('--serial', required=True)
args = parser.parse_args()
package = 'io.github.brijoe.psrift'
out = Path(__file__).resolve().parents[1] / 'build' / 'smoke'
out.mkdir(parents=True, exist_ok=True)

def adb(*cmd):
    return subprocess.run(['adb', '-s', args.serial, *cmd], check=True, capture_output=True, timeout=30).stdout

def tree():
    adb('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP')
    dump = adb('shell', 'uiautomator', 'dump', '/data/local/tmp/PsRiftSmoke.xml')
    assert b'dumped to:' in dump, 'UI capture unavailable (screen locked or no accessibility root); never read a stale dump'
    adb('pull', '/data/local/tmp/PsRiftSmoke.xml', str(out / 'current.xml'))
    root = ET.parse(out / 'current.xml').getroot()
    assert any(n.get('package') == package for n in root.iter('node')), 'PsRift not visible; stopping to avoid interacting with another app'
    return root

def texts(root):
    return [n.get('text', '') for n in root.iter('node') if n.get('text')]

def expect(fragment, root=None):
    root = root if root is not None else tree()
    assert any(fragment in t for t in texts(root)), f'Missing UI text: {fragment}'
    return root

def tap(fragment):
    root = tree()
    for n in root.iter('node'):
        if fragment in n.get('text', '') and n.get('clickable') == 'true':
            x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
            adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))
            return
    raise AssertionError(f'No clickable target: {fragment}')

def key(code):
    adb('shell', 'input', 'keyevent', code)

def save(name):
    root = tree()
    ET.ElementTree(root).write(out / f'{name}.xml', encoding='utf-8')
    (out / f'{name}.png').write_bytes(adb('exec-out', 'screencap', '-p'))
    return root

# Start only our activity, without clearing data or replacing other apps.
adb('shell', 'am', 'force-stop', package)
adb('shell', 'am', 'start', '-W', '-n', package+'/.MainActivity')
root = tree()
assert root.get('rotation') in ('1','3'), 'Expected landscape'
assert any(n.get('class')=='android.widget.Button' and n.get('focused')=='true' for n in root.iter('node')), 'No initial focus'
# Resolve the language once, then run both languages.
if any('设置' in t for t in texts(root)): tap('设置')
else: tap('Settings')
tap('English')
expect('Settings')
key('KEYCODE_BUTTON_B')
expect('Connect')
# D-pad and A use the native key handling path (injected, not a physical controller).
key('KEYCODE_DPAD_RIGHT'); key('KEYCODE_DPAD_DOWN'); key('KEYCODE_BUTTON_A')
expect('Settings')
key('KEYCODE_BUTTON_B')
key('KEYCODE_BUTTON_A')
expect('Demo flow')
key('KEYCODE_BUTTON_B')
expect('Connect')
time.sleep(4.6)
expect('Connect')  # cancelled callbacks cannot reopen the placeholder
# Resume and exercise the end/rest confirmation without touching a real PS5.
key('KEYCODE_BUTTON_A'); time.sleep(4.6)
expect('DEMO SCENE')
key('KEYCODE_BUTTON_START')
expect('Quick panel')
tap('Touchpad')
expect('Touchpad')
key('KEYCODE_BUTTON_B')
expect('Quick panel')
tap('End session')
expect('End this session')
tap('Disconnect & rest')
expect('Rest the console')
root = tree()
assert any(n.get('focused')=='true' and n.get('text')=='Back' for n in root.iter('node')), 'Rest must default to Back'
key('KEYCODE_BUTTON_B')
expect('End this session')
tap('Disconnect only')
expect('Connect')
# Real InputDevice enumeration; only injected buttons are tested automatically.
tap('Controls')
expect('Retroid Pocket 6')
key('KEYCODE_BUTTON_X')
expect('KEYCODE_BUTTON_X')
save('InputEnglish')
key('KEYCODE_BUTTON_B')
tap('Settings'); tap('简体中文')
expect('设置')
key('KEYCODE_BUTTON_B')
root = save('HomeChinese')
expect('连接', root)
# A background transition must cancel an in-progress simulation.
key('KEYCODE_BUTTON_A'); key('KEYCODE_HOME')
adb('shell', 'am', 'start', '-W', '-n', package+'/.MainActivity')
expect('连接')
save('HomeChinese')
print('PASS: native landscape launch, injected D-pad/A/B, cancel, modal back stack, rest confirmation, language persistence, device enumeration, pause/resume. Physical sticks/triggers remain manual.')
