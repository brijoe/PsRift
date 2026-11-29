from copy import deepcopy
from streamComparisonPolicy import compare_conditions

r = {'device': 'RP6', 'requestedCodec': 'H264', 'requestedWidth': 1920, 'requestedHeight': 1080,
     'requestedFps': 60, 'requestedBitrateKbps': 15000, 'nativeSha256': 'a'*64,
     'sceneControlled': True, 'networkConditionsControlled': True,
     'gameplayInputSent': False, 'consoleRestRequested': False}
checks = 0

def check(value, label):
    global checks
    checks += 1
    if not value:
        raise AssertionError(label)

s = compare_conditions(r, r)
check(s['controlledComparison'] and s['matchingRequestedConfiguration'], 'fully recorded equal setup')
check(not s['playabilityCertified'], 'comparison never certifies playability')
for field, value in [('requestedCodec', 'H265'), ('requestedWidth', 1280), ('requestedHeight', 720),
                     ('requestedFps', 30), ('requestedBitrateKbps', 25000), ('device', 'other')]:
    other = deepcopy(r); other[field] = value
    s = compare_conditions(r, other)
    check(not s['controlledComparison'] and field in s['mismatched'], 'config mismatch '+field)
other = deepcopy(r); other.pop('requestedCodec')
check(not compare_conditions(r, other)['matchingRequestedConfiguration'], 'historical missing codec not inferred')
other = deepcopy(r); other['sceneControlled'] = False
check(not compare_conditions(r, other)['controlledComparison'], 'uncontrolled scene not causal comparison')
other = deepcopy(r); other['networkConditionsControlled'] = False
check(not compare_conditions(r, other)['controlledComparison'], 'uncontrolled network disclosed')
other = deepcopy(r); other['nativeSha256'] = 'b'*64
check(compare_conditions(r, other)['nativeLibraryChanged'], 'library difference explicit')
other = deepcopy(r); other['nativeSha256'] = 'unknown'
check(not compare_conditions(r, other)['controlledComparison'], 'invalid library fingerprint')
other = deepcopy(r); other['gameplayInputSent'] = True
check(not compare_conditions(r, other)['controlledComparison'], 'passive scope changed')
check(not compare_conditions({}, {})['controlledComparison'], 'empty report not comparable')
print(f'PASS: {checks} comparison-condition checks. No causal or playability certification.')
