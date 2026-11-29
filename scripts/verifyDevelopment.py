"""Non-device regression entry point. Never connects to ADB, installs or publishes.
Dependencies must already be available; no implicit downloads/installations.
Reports each gate independently and returns failure if any requested gate fails.
"""
from pathlib import Path
import argparse
import datetime
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import time

parser = argparse.ArgumentParser()
parser.add_argument('--android', action='store_true', help='Build app and instrumentation APKs using cached Gradle inputs')
parser.add_argument('--linux-ui', action='store_true', help='Build Qt frontend, CTest and offscreen smoke; not SteamOS hardware testing')
parser.add_argument('--aapt2', type=Path, help='Optional host-specific AAPT2 override')
a = parser.parse_args()
root = Path(__file__).resolve().parents[1]
output = root/'android/build/offlineRegression'
output.mkdir(parents=True, exist_ok=True)
temp = Path(tempfile.mkdtemp(prefix='PsRiftOffline-'))
commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip()
dirty = bool(subprocess.check_output(['git', 'status', '--porcelain'], cwd=root, text=True).strip())
report = {'sourceCommit': commit, 'workingTreeDirty': dirty,
          'startedAtUtc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
          'deviceAccessed': False, 'releaseAccessed': False,
          'playabilityCertified': False, 'hostArchitecture': os.uname().machine, 'gates': []}


def gate(name, command, env=None):
    start = time.monotonic()
    print('\n=== '+name+' ===', flush=True)
    try:
        result = subprocess.run(command, cwd=root, env=env, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, text=True)
        code, text = result.returncode, result.stdout
    except OSError as error:
        code, text = 127, type(error).__name__+': '+str(error)+'\n'
    log = output/(name+'.log')
    log.write_text(text)
    print(text[-5000:], end='' if text.endswith('\n') else '\n', flush=True)
    report['gates'].append({'name': name, 'passed': code == 0, 'exitCode': code,
                            'durationSeconds': round(time.monotonic()-start, 3),
                            'log': str(log.relative_to(root)),
                            'logSha256': hashlib.sha256(log.read_bytes()).hexdigest()})
    print(('PASS ' if code == 0 else 'FAIL ')+name, flush=True)


gate('java-policy', ['bash', 'scripts/testNativePolicy.sh'])
gate('javascript-core', ['npm', 'test'])
gate('prototype-consistency', ['npm', 'run', 'check:build'])
for name, script in [('native-provenance', 'verifyNative.py'),
                     ('audio-unlock-fault', 'testAudioDecoderUnlock.py'),
                     ('frame-unit-boundary-candidate', 'testFrameUnitBounds.py'),
                     ('audio-ring-integration', 'testAudioBufferNative.py'),
                     ('wifi-lease-ownership', 'testStreamWifiLock.py'),
                     ('codec-capability-boundaries', 'testVideoCodecSupport.py'),
                     ('report-coverage', 'testStreamSampleMetrics.py'),
                     ('comparison-validity', 'testStreamComparisonPolicy.py'),
                     ('device-interruption-guard', 'testDeviceCheckPolicy.py'),
                     ('source-hygiene', 'checkSource.py')]:
    gate(name, [sys.executable, str(root/'scripts'/script)])
gate('pcm-buffer-policy-build', ['g++', '-std=c++14', '-Wall', '-Wextra', '-Werror', '-pedantic',
                               '-Iandroid/native', 'android/native/AudioBufferPolicyTest.cpp',
                               '-o', str(temp/'AudioBufferPolicyTest')])
if report['gates'][-1]['passed']:
    gate('pcm-buffer-policy-simulation', [str(temp/'AudioBufferPolicyTest')])
if a.android:
    command = [str(root/'android/gradlew'), '-p', 'android', '--offline',
               '-PpsRiftTestRunner=io.github.brijoe.psrift.StreamOverlayChecks']
    if a.aapt2:
        command.append('-Pandroid.aapt2FromMavenOverride='+str(a.aapt2.resolve()))
    command += ['assembleDebug', 'assembleDebugAndroidTest']
    gate('android-build-only', command)
if a.linux_ui:
    gate('linux-ui-configure', ['cmake', '-S', 'steamos', '-B', 'steamos/build', '-DCMAKE_BUILD_TYPE=Release'])
    gate('linux-ui-build', ['cmake', '--build', 'steamos/build', '-j2'])
    gate('linux-policy-and-process', ['ctest', '--test-dir', 'steamos/build', '--output-on-failure'])
    env = os.environ.copy()
    env.update(QT_QPA_PLATFORM='offscreen', QT_QUICK_BACKEND='software',
               QV4_FORCE_INTERPRETER='1', QML_DISABLE_DISK_CACHE='1')
    gate('linux-qml-smoke-only', [str(root/'steamos/build/PsRiftSteamOS'), '--smoke-test'], env)
report['allRequestedGatesPassed'] = all(g['passed'] for g in report['gates'])
report['finishedAtUtc'] = datetime.datetime.now(datetime.timezone.utc).isoformat()
(output/'report.json').write_text(json.dumps(report, indent=2)+'\n')
print('\nReport:', output/'report.json')
print('Passed gates:', sum(g['passed'] for g in report['gates']), '/', len(report['gates']))
print('No device/stream/audio-quality certification. Test executable retained at', temp)
sys.exit(0 if report['allRequestedGatesPassed'] else 1)
