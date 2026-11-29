"""Fail-closed foreground policy for instrumentation; no account/storage inspection."""
import re

NO_ACTIVITY_RUNNERS = frozenset({'NativeBackendChecks', 'BackendSafetyChecks', 'WifiLockChecks', 'LanDiscoveryChecks'})


def resumed_components(activity_dump):
    components = set()
    observed_resumed_record = False
    for line in activity_dump.splitlines():
        if not re.search(r'(?:mResumedActivity|topResumedActivity|ResumedActivity)\s*[:=]', line):
            continue
        if re.search(r'[:=]\s*null\s*$', line):
            continue
        observed_resumed_record = True
        match = re.search(r'\b([A-Za-z][A-Za-z0-9_.]*/[A-Za-z0-9_.$]+)', line)
        if match:
            package, activity = match.group(1).split('/', 1)
            if activity.startswith('.'):
                activity = package + activity
            components.add(package + '/' + activity)
        else:
            raise ValueError('Unrecognized resumed record; foreground safety is unknown')
    if not observed_resumed_record or not components:
        raise ValueError('Foreground state unavailable; refusing an invasive test')
    return components


def safety_reason(activity_dump, runner):
    components = resumed_components(activity_dump)
    for component in components:
        package, activity = component.split('/', 1)
        if package == 'io.github.brijoe.psrift' and activity.endswith('.RealStreamActivity'):
            return 'PsRift session UI is resumed; instrumentation could stop its process.'
        if package == 'io.github.brijoe.psrift' and activity.endswith('.PairingActivity'):
            return 'PsRift pairing UI is resumed; instrumentation could discard in-progress setup.'
        if runner not in NO_ACTIVITY_RUNNERS and package == 'io.github.yazanj082.momiji':
            return 'Reference app is foreground; this test could switch away from pairing or playback.'
    return None
