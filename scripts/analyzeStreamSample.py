"""Summarize sanitized passive stream samples without hiding intentional PCM silence.
Not a latency/audio-quality certification. Pass sample JSON paths explicitly.
"""
from pathlib import Path
import argparse
import json
import statistics
from streamSampleMetrics import summarize
from streamComparisonPolicy import compare_conditions

p=argparse.ArgumentParser()
p.add_argument('samples',nargs='+',type=Path)
a=p.parse_args()
if len(a.samples)==2:
    conditions=compare_conditions(json.loads(a.samples[0].read_text()),json.loads(a.samples[1].read_text()))
    print('Comparison conditions:',json.dumps(conditions,ensure_ascii=False))
for path in a.samples:
    report=json.loads(path.read_text())
    print('\nSample:',path.name)
    print('Duration ms:',report.get('durationMs'),'first frame ms:',report.get('firstMeasuredFpsAfterMs'),'terminal:',report.get('terminal'))
    coverage=summarize(report)
    print('Video coverage:',json.dumps(coverage['video'],ensure_ascii=False))
    if coverage['native'] is not None:
        print('Equivalent emitted silence fraction at assumed48kHz:',round(coverage['native']['equivalentSilenceFraction']*100,3),'%')
    samples=report.get('samples',[])
    for name in ['fps','bitrateMbps','intervalLossPercent','decodeAvgMs','decodePeakMs','frameGapPeakMs']:
        values=[s[name] for s in samples if isinstance(s.get(name),(int,float)) and not s.get('stale',False)]
        if values:print(name,'count',len(values),'mean',round(statistics.mean(values),3),'min',round(min(values),3),'max',round(max(values),3))
    native=report.get('nativeSamples',[])
    if not native:
        print('Native diagnostics unavailable; do not interpret as zero underruns.');continue
    first=native[0]['values'];last=native[-1]['values']
    if len(first)<16 or len(last)<16:raise SystemExit('Invalid native diagnostic array')
    duration=(last[0]-first[0])/1e6
    if duration<=0:raise SystemExit('Non-monotonic native sample timestamps')
    def delta(i):
        value=last[i]-first[i]
        if value<0:raise ValueError('Counter reset within sample')
        return value
    missing=delta(2)
    intentional=delta(16) if len(first)>=20 and len(last)>=20 else 0
    print('Native elapsed seconds:',round(duration,3),'schema:',2 if len(last)>=20 else 1)
    print('Underflow callback delta:',delta(1),'missing sample frames:',missing)
    print('Intentional silence frames:',intentional,'total emitted silence frames:',missing+intentional)
    print('Equivalent silence ms at 48kHz (assumption, not API-reported sample rate):',round((missing+intentional)/48,3))
    print('Overflows:',delta(3),'overflow bytes:',delta(4),'catch-up skipped ms:',delta(5))
    for kind,start in [('audio',6),('video',10)]:
        calls=delta(start)
        print(kind,'input calls',calls,'failures',delta(start+1),'mean wait us',round(delta(start+2)/calls,3) if calls else None,'cumulative peak us',last[start+3])
    if len(last)>=20:print('Rebuffer events:',delta(17),'target buffer ms:',last[18])
