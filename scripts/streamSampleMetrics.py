"""Pure metric-only report analysis. No device access, playback or certification."""
import math
import statistics


def finite(value):
    return isinstance(value, (int, float)) and not isinstance(value, bool) and math.isfinite(value)


def summarize(report, assumed_audio_rate=48000):
    if not finite(assumed_audio_rate) or assumed_audio_rate <= 0:
        raise ValueError('Audio-rate assumption must be positive')
    samples = report.get('samples', [])
    result = {'firstFrameObserved': finite(report.get('firstMeasuredFpsAfterMs')),
              'terminal': report.get('terminal') is True, 'metrics': {},
              'sampleCount': len(samples), 'native': None}
    last_elapsed = -1
    valid_fps = zero_fps = missing_fps = 0
    zero_run_ms = longest_zero_run_ms = fps_coverage_ms = 0
    for sample in samples:
        elapsed = sample.get('elapsedMs')
        if not finite(elapsed) or elapsed <= last_elapsed or elapsed < 0:
            raise ValueError('Observation timestamps must increase')
        step = 0 if last_elapsed < 0 else elapsed-last_elapsed
        # A long observation gap is missing evidence, not continuous measured video.
        covered = step if 0 < step <= 2500 else 0
        fps = sample.get('fps')
        if sample.get('stale', False) or not finite(fps) or fps < 0:
            missing_fps += 1
            zero_run_ms = 0
        else:
            valid_fps += 1
            fps_coverage_ms += covered
            if fps == 0:
                zero_fps += 1
                zero_run_ms += covered
                longest_zero_run_ms = max(longest_zero_run_ms, zero_run_ms)
            else:
                zero_run_ms = 0
        last_elapsed = elapsed
    result['video'] = {'validFpsObservations': valid_fps, 'zeroFpsObservations': zero_fps,
                       'missingFpsObservations': missing_fps, 'fpsCoverageMs': fps_coverage_ms,
                       'zeroFpsFraction': zero_fps/valid_fps if valid_fps else None,
                       'longestSampledZeroFpsRunMs': longest_zero_run_ms}
    for name in ['fps', 'bitrateMbps', 'intervalLossPercent', 'decodeAvgMs', 'decodePeakMs', 'frameGapPeakMs']:
        values = [s[name] for s in samples if finite(s.get(name)) and s[name] >= 0 and not s.get('stale', False)]
        if values:
            result['metrics'][name] = {'count': len(values), 'mean': statistics.mean(values),
                                       'min': min(values), 'max': max(values)}
    native = report.get('nativeSamples', [])
    if not native:
        return result
    previous = None
    for observation in native:
        values = observation.get('values', [])
        if len(values) not in (16, 20) or any(not isinstance(x, int) or isinstance(x, bool) or x < 0 for x in values):
            raise ValueError('Malformed native counter schema')
        if values[0] <= 0 or (len(values) == 20 and values[19] != 2):
            raise ValueError('Unknown native counter schema or timestamp')
        if previous is not None:
            if len(values) != len(previous) or values[0] < previous[0]:
                raise ValueError('Native schema or clock changed within sample')
            # All first16 fields are cumulative. 18 is a target, not a counter.
            if any(values[i] < previous[i] for i in range(1, 16)):
                raise ValueError('Native counter reset within sample')
            if len(values) == 20 and any(values[i] < previous[i] for i in (16, 17)):
                raise ValueError('Buffer counter reset within sample')
        previous = values
    first, last = native[0]['values'], native[-1]['values']
    duration_us = last[0]-first[0]
    if duration_us <= 0:
        # One sample or repeated stale samples cannot establish rates.
        return result
    def delta(index):
        return last[index]-first[index]
    missing = delta(2)
    intentional = delta(16) if len(last) == 20 else 0
    silence_seconds = (missing+intentional)/assumed_audio_rate
    result['native'] = {'schema': 2 if len(last) == 20 else 1,
                        'elapsedSeconds': duration_us/1e6,
                        'underflowCallbacks': delta(1), 'missingFrames': missing,
                        'intentionalSilenceFrames': intentional,
                        'totalEmittedSilenceFrames': missing+intentional,
                        'assumedAudioRate': assumed_audio_rate,
                        'equivalentSilenceSeconds': silence_seconds,
                        'equivalentSilenceFraction': silence_seconds/(duration_us/1e6),
                        'overflows': delta(3), 'overflowBytes': delta(4), 'catchupSkippedMs': delta(5)}
    for kind, start in [('audio', 6), ('video', 10)]:
        calls = delta(start)
        result['native'][kind] = {'inputCalls': calls, 'inputFailures': delta(start+1),
                                  'meanWaitUs': delta(start+2)/calls if calls else None,
                                  'cumulativePeakWaitUs': last[start+3]}
    if len(last) == 20:
        result['native']['rebufferEvents'] = delta(17)
        result['native']['targetBufferMs'] = last[18]
    return result
