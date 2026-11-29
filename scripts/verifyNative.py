"""Verify the explicitly reviewed source-built ARM64 backend for this development build."""
from pathlib import Path
import hashlib
import json
import sys

root = Path(__file__).resolve().parents[1]
library = root / 'android/app/src/main/jniLibs/arm64-v8a/libchiaki-jni.so'
expected = '70a308ef1e9096f310a05a7341e74637d492b4d908d7d25268532e5971b300f8'
manifest=json.loads((root/'android/native/BackendManifest.json').read_text())
if manifest['sha256']!=expected:
    sys.exit('Native manifest does not match the reviewed library hash.')
for name,digest in manifest['patches'].items():
    if hashlib.sha256((root/'patches'/name).read_bytes()).hexdigest()!=digest:
        sys.exit('Native source patch changed; rebuild and update provenance deliberately.')
actual = hashlib.sha256(library.read_bytes()).hexdigest()
if actual != expected:
    sys.exit('Native binary mismatch; review provenance before packaging.')
print('PASS: source-built ARM64 JNI SHA256 matches reviewed audio-unlock/diagnostics artifact. See docs/NativeRebuild.md.')
