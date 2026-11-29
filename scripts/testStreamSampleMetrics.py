"""Deterministic report semantics: missing != zero, first frame != smooth stream."""
from copy import deepcopy
from streamSampleMetrics import summarize

checks = 0

def check(condition, label):
    global checks
    checks += 1
    if not condition:
        raise AssertionError(label)


def fails(report):
    try:
        summarize(report)
    except ValueError:
        return True
    return False

r = {'firstMeasuredFpsAfterMs': 1000, 'terminal': False,
     'samples': [{'elapsedMs': 1000, 'fps': 60}, {'elapsedMs': 2000, 'fps': 0},
                 {'elapsedMs': 3000, 'fps': 0}, {'elapsedMs': 4000, 'fps': None},
                 {'elapsedMs': 5000, 'fps': 0, 'stale': True}, {'elapsedMs': 6000, 'fps': 60}]}
s = summarize(r)
check(s['firstFrameObserved'], 'first-frame fact retained')
check(s['video']['zeroFpsObservations'] == 2, 'zero fps captured')
check(s['video']['missingFpsObservations'] == 2, 'missing not healthy zero')
check(s['video']['zeroFpsFraction'] == .5, 'zero-fps fraction')
check(s['video']['longestSampledZeroFpsRunMs'] == 2000, 'sampled stall duration')
check(s['native'] is None, 'unavailable native not zero underruns')
a = [0]*20; a[0] = 1_000_000; a[19] = 2
b = a.copy(); b[0] = 2_000_000; b[1] = 3; b[2] = 480; b[16] = 480; b[18] = 40
r['nativeSamples'] = [{'values': a}, {'values': b}]
s = summarize(r)
check(s['native']['totalEmittedSilenceFrames'] == 960, 'intentional plus actual silence')
check(s['native']['equivalentSilenceFraction'] == .02, 'rate assumption explicit')
check(s['native']['audio']['meanWaitUs'] is None, 'zero input calls is unavailable average')
check(s['native']['schema'] == 2, 'schema from actual array')
bad = deepcopy(r); bad['nativeSamples'][1]['values'][19] = 3
check(fails(bad), 'unknown schema rejected')
bad = deepcopy(r); bad['nativeSamples'].append({'values': a})
check(fails(bad), 'counter/clock reset rejected')
bad = deepcopy(r); bad['samples'][1]['elapsedMs'] = 1000
check(fails(bad), 'duplicate observation clock rejected')
s = summarize({'samples': [], 'nativeSamples': [{'values': a}]})
check(s['native'] is None and not s['firstFrameObserved'], 'single native observation cannot prove rates')
s = summarize({'samples': [{'elapsedMs': 1000, 'fps': 0}, {'elapsedMs': 7000, 'fps': 0}]})
check(s['video']['longestSampledZeroFpsRunMs'] == 0, 'missing six-second span is not observed stall')
s = summarize({'samples': [{'elapsedMs': 1000, 'fps': float('nan')}]})
check(s['video']['missingFpsObservations'] == 1, 'NaN unavailable')
print(f'PASS: {checks} report coverage and silence-accounting checks. Not a playability certification.')
