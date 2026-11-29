"""Comparison validity is separate from metric differences; no automatic winner."""
import re

CONFIG = ('device', 'requestedCodec', 'requestedWidth', 'requestedHeight', 'requestedFps', 'requestedBitrateKbps')


def compare_conditions(first, second):
    unknown = []
    mismatched = []
    for field in CONFIG:
        a, b = first.get(field), second.get(field)
        if a is None or b is None:
            unknown.append(field)
        elif a != b:
            mismatched.append(field)
    for report, label in [(first, 'first'), (second, 'second')]:
        if not re.fullmatch(r'[a-fA-F0-9]{64}', str(report.get('nativeSha256', ''))):
            unknown.append(label + '.nativeSha256')
        if report.get('sceneControlled') is not True:
            unknown.append(label + '.sceneControlled')
        if report.get('networkConditionsControlled') is not True:
            unknown.append(label + '.networkConditionsControlled')
        if report.get('gameplayInputSent') is not False or report.get('consoleRestRequested') is not False:
            unknown.append(label + '.passiveActions')
    return {'matchingRequestedConfiguration': not any(f in mismatched or f in unknown for f in CONFIG),
            'controlledComparison': not unknown and not mismatched,
            'mismatched': mismatched, 'unknownOrUncontrolled': unknown,
            'nativeLibraryChanged': first.get('nativeSha256') != second.get('nativeSha256'),
            'playabilityCertified': False,
            'interpretation': 'Metric differences do not establish causality or audible quality.'}
