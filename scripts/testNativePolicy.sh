#!/usr/bin/env bash
set -euo pipefail
root="$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
testDir="$(mktemp -d "${TMPDIR:-/tmp}/PsRiftPolicy.XXXXXX")"
src="$root/android/app/src/main/java/io/github/brijoe/psrift"
javac -d "$testDir" \
  "$src/SessionModel.java" \
  "$src/stream/BrowserChoicePolicy.java" "$src/stream/ConsoleReadyGate.java" \
  "$src/stream/DpadState.java" "$src/stream/StreamInputGate.java" \
  "$src/stream/StreamChordArbiter.java" "$src/stream/StreamTelemetry.java" "$src/stream/StreamProfile.java" "$src/stream/StreamSettings.java" "$src/stream/NativeDiagnostics.java" \
  "$src/stream/VideoFit.java" "$src/stream/VideoReadiness.java" "$src/stream/WakeCredential.java" \
  "$root"/android/test/*.java
for test in BrowserChoicePolicyTest ConsoleReadyGateTest DpadStateTest SessionModelTest StreamInputGateTest StreamTelemetryTest StreamUiInputTest VideoReadinessTest StreamProfileTest NativeDiagnosticsTest StreamSettingsTest VideoFitModeTest; do
  java -ea -cp "$testDir" "$test"
done
printf 'Compiled test classes retained at %s\n' "$testDir"
