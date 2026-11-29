from deviceCheckPolicy import resumed_components, safety_reason

checks = 0

def check(value, name):
    global checks
    checks += 1
    if not value:
        raise AssertionError(name)


def dump(component):
    return 'mResumedActivity: ActivityRecord{abc u0 ' + component + ' t123}'

home = dump('io.github.brijoe.psrift/.ComposeHomeActivity')
stream = dump('io.github.brijoe.psrift/.stream.RealStreamActivity')
pair = dump('io.github.brijoe.psrift/.stream.PairingActivity')
reference = dump('io.github.yazanj082.momiji/com.metallic.chiaki.regist.RegistActivity')
check(safety_reason(home, 'ComposeShellChecks') is None, 'idle home can run UI test')
for runner in ['NativeBackendChecks', 'ComposeShellChecks', 'WifiLockChecks']:
    check(safety_reason(stream, runner) is not None, 'every runner avoids killing active PsRift session')
check(safety_reason(pair, 'NativeBackendChecks') is not None, 'no runner discards pairing')
check(safety_reason(reference, 'ComposeShellChecks') is not None, 'reference pairing preserved')
check(safety_reason(reference, 'BrowserReturnChecks') is not None, 'browser test may switch reference away')
check(safety_reason(reference, 'WifiLockChecks') is None, 'no-activity lock test allowed')
check(safety_reason(reference, 'NativeBackendChecks') is None, 'no-activity JNI test allowed')
check(safety_reason(reference+'\n'+stream, 'WifiLockChecks') is not None, 'split-screen active stream protected')
check(resumed_components(home)=={'io.github.brijoe.psrift/io.github.brijoe.psrift.ComposeHomeActivity'}, 'normalize relative activity')
check(len(resumed_components(home+'\n'+home))==1, 'duplicate resumed records deduplicated')
check(safety_reason(dump('com.android.launcher3/.Launcher'), 'StreamOverlayChecks') is None, 'launcher idle')
for text in [home+'\nmResumedActivity: unknown-format', '', 'mResumedActivity: null', 'mResumedActivity: unknown-format', 'Hist #0 io.github.brijoe.psrift/.ComposeHomeActivity']:
    failed = False
    try:
        safety_reason(text, 'ComposeShellChecks')
    except ValueError:
        failed = True
    check(failed, 'unknown foreground fails closed')
print(f'PASS: {checks} device-test interruption policy checks. No device commands executed.')
