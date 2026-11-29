"""Build and run one explicit instrumentation target; shell exit 0 is not a PASS.
Never prints runtime arguments or reads private app data. See docs/Testing.md.
"""
from pathlib import Path
import argparse
import os
import subprocess
import sys
from deviceCheckPolicy import safety_reason

p=argparse.ArgumentParser()
p.add_argument('--serial',required=True)
p.add_argument('--runner',required=True,choices=['ComposeShellChecks','BackendSafetyChecks','NativeBackendChecks','BrowserReturnChecks','PairingUiChecks','LanDiscoveryChecks','StreamOverlayChecks','WifiLockChecks'])
p.add_argument('--aapt2')
a=p.parse_args()
root=Path(__file__).resolve().parents[1]
runner='io.github.brijoe.psrift.'+a.runner

def ensure_safe():
    state=subprocess.run(['adb','-s',a.serial,'shell','dumpsys','activity','activities'],capture_output=True,text=True,timeout=15)
    if state.returncode:
        sys.exit('Cannot verify foreground state; device check skipped.')
    try:
        reason=safety_reason(state.stdout,a.runner)
    except ValueError as error:
        sys.exit(str(error))
    if reason:
        sys.exit('Device check skipped: '+reason)

ensure_safe()
command=[str(root/'android/gradlew'),'-p',str(root/'android'),f'-PpsRiftTestRunner={runner}','assembleDebugAndroidTest']
if a.aapt2:command.insert(-1,'-Pandroid.aapt2FromMavenOverride='+a.aapt2)
subprocess.run(command,cwd=root,check=True)
ensure_safe()  # User may have resumed pairing/play while Gradle was building.
subprocess.run(['adb','-s',a.serial,'install','-r',str(root/'android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')],check=True)
ensure_safe()
r=subprocess.run(['adb','-s',a.serial,'shell','am','instrument','-w','io.github.brijoe.psrift.test/'+runner],capture_output=True,text=True)
print(r.stdout)
if r.returncode or 'PASS:' not in r.stdout or any(x in r.stdout for x in ('FAIL','Process crashed','INSTRUMENTATION_FAILED')):
    sys.exit('Device check did not explicitly pass.')
